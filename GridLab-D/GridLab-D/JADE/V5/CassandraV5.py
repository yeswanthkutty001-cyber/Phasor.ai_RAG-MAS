import os
import json
import asyncio
import datetime as dt
from datetime import datetime, timedelta
import opendssdirect as dss
from cassandra.cluster import Cluster
from cassandra.query import SimpleStatement
import websockets
import random

# Set up Cassandra connection
cluster = Cluster(['127.0.0.1'])  # Replace with your Cassandra cluster IP
session = cluster.connect('i9')  # Replace 'i9' with your keyspace name

# Set up WebSocket communication
last_offset = {}  # Dictionary to keep track of the last index of data sent

# A dictionary to store unprocessed requests with their timestamps
unprocessed_requests = {}

fault_added = False
fault_object = "None"
fault_time = "None"
total_seconds = 0
adjusted_frequency = 50
num_bus = 9

# Global variables
control_pause = False  # This should be set according to your control logic
pause_event = asyncio.Event()

def set_pause(state: bool):
    global control_pause
    control_pause = state
    if not state:
        pause_event.set()  # Resume the simulation if state is False

async def handle_communication_message(message):
    try:
        # Parse the incoming WebSocket message
        request = json.loads(message)
        sequence_number = request.get("sequence_number")
        request_type = request.get("requestType")
        message_type = request.get("message_type")
        receiver_bus_id = request.get("receiver_bus_id")
        message_content = request.get("message")
        timestamp = request.get("timestamp")
        source = request.get("Source")  # Assuming 'Source' is included in the message for identification

        # Format the timestamp to match the Cassandra TIMESTAMP format
        timestamp = datetime.strptime(timestamp, "%Y-%m-%d %H:%M:%S.%f")

        # Check if there are already existing entries with the same sender, receiver, and timestamp
        check_query = SimpleStatement("""
            SELECT timestamp FROM communication_logs
            WHERE sender_bus_id = %s AND receiver_bus_id = %s AND timestamp = %s
        """)
        existing_rows = list(session.execute(check_query, (source, receiver_bus_id, timestamp)))

        if existing_rows:
            # If existing rows found, print an error message
            existing_timestamp = existing_rows[0].timestamp
            print(f"Error: Duplicate message at timestamp {timestamp}. Already received message at timestamp {existing_timestamp}.")
        else:
            # Prepare the insert statement without message_hash
            insert_statement = """
                INSERT INTO communication_logs (
                    sender_bus_id, 
                    receiver_bus_id, 
                    timestamp, 
                    sequence_number, 
                    message, 
                    message_type, 
                    acknowledgement
                ) VALUES (%s, %s, %s, %s, %s, %s, %s)
            """

            # Execute the insert statement
            await asyncio.to_thread(
                session.execute,
                SimpleStatement(insert_statement),
                (source, receiver_bus_id, timestamp, sequence_number, message_content, message_type, 'NONE')
            )

            print(f"\nInserted communication log: {message}")

    except Exception as e:
        print(f"Error handling communication message: {e}")

async def handle_acknowledgement_message(message):
    try:
        # Parse the received message
        request = json.loads(message)
        sequence_number = request.get("sequence_number")
        source = request.get("Source")
        receiver_bus_id = request.get("receiver_bus_id")
        acknowledgement_timestamp = request.get("acknowledgement")
        received_timestamp = request.get("timestamp")  # Extract the timestamp from the message

        # Ensure timestamps are in the correct format (ISO 8601)
        try:
            received_timestamp = datetime.strptime(received_timestamp, "%Y-%m-%d %H:%M:%S.%f")
            acknowledgement_timestamp = datetime.strptime(acknowledgement_timestamp, "%Y-%m-%d %H:%M:%S.%f")
        except ValueError as e:
            print(f"Error parsing timestamps: {e}")
            return False  # Return False to indicate failure

        # Query the database to find rows using the received timestamp
        query = SimpleStatement("""
            SELECT * FROM communication_logs
            WHERE sender_bus_id = %s AND receiver_bus_id = %s AND timestamp = %s
            """)
        rows = list(session.execute(query, (receiver_bus_id, source, received_timestamp)))

        if not rows:
            print("Error: Corrupted data. No matching entry found for the received acknowledgment.")
            # Add to unprocessed_requests for reprocessing
            return False  # Return False to indicate failure

        # If multiple rows are found, use the latest row based on timestamp
        if len(rows) > 1:
            rows.sort(key=lambda row: row.timestamp, reverse=True)  # Sort by timestamp
            row = rows[0]  # Use the latest row
            print("Warning: Multiple entries found. Using the latest entry!")
        else:
            row = rows[0]  # Only one row, use it directly

        # Check if the sequence number matches
        if row.sequence_number == sequence_number:
            if row.acknowledgement == 'NONE':  # Check if acknowledgment is 'NONE'
                # Update the Acknowledgement field
                update_query = SimpleStatement("""
                    UPDATE communication_logs
                    SET acknowledgement = %s
                    WHERE sender_bus_id = %s AND receiver_bus_id = %s AND timestamp = %s
                    """)
                session.execute(update_query, (f"ACK({acknowledgement_timestamp})", receiver_bus_id, source, received_timestamp))
                print("Acknowledgement updated successfully.")
                return True  # Return True to indicate success
            else:
                print(f"Error: Duplicate acknowledgement. Acknowledgement timestamp: {acknowledgement_timestamp}, Already acknowledged at time: {row.acknowledgement}")
                return False  # Return False to indicate failure
        else:
            print(f"Row: {row}\nSequence number mismatch. Acknowledgement not updated.")
            # Add to unprocessed_requests for reprocessing
            return False  # Return False to indicate failure
            
    except Exception as e:
        print(f"Error handling acknowledgement message: {e}")
        return False  # Return False to indicate failure

async def reprocess_unprocessed_requests():
    while True:
        if len(unprocessed_requests) > 0:
            current_time = datetime.now()
            for timestamp, request in list(unprocessed_requests.items()):
                elapsed_time = (current_time - timestamp).total_seconds() * 1000  # Convert to milliseconds
                if elapsed_time > 15:  # Check if the request is older than 15ms
                    print(f"\n{current_time} Reprocessing request with request: {request}")
                    try:
                        # Reprocess the message
                        success = await handle_acknowledgement_message(request)

                        # If the request was successfully processed, remove it from unprocessed_requests
                        if success:
                            unprocessed_requests.pop(timestamp)
                        else:
                            # Update the timestamp for further reprocessing
                            unprocessed_requests[datetime.now()] = unprocessed_requests.pop(timestamp)

                    except Exception as e:
                        print(f"Error reprocessing request: {e}")
                        # Update the timestamp for further reprocessing
                        unprocessed_requests[datetime.now()] = unprocessed_requests.pop(timestamp)
        
        await asyncio.sleep(0.01)  # Wait for 10ms before checking again

async def data_server(websocket, path):

    global fault_added
    global fault_type
    global fault_object
    global fault_time
    global control_pause

    async for message in websocket:
        print("\nDEBUG:", message)
        print("FAULT_OBJECTD:", fault_object)
        request = json.loads(message)
        request_type = request.get("requestType")
        source = request.get("Source")
        connected_objects = request.get("ConnectedObjects")

        if request_type == "Value":
            print(f"Processing Value request from Source: {request}")

            if source == "MasterAgent":
                # Process data for MasterAgent by querying circuit_data and misc_data tables
                final_data = {"requestType": "Value"}  # Add requestType to the final data
                data_to_send = False  # Flag to check if there's any new data to send

                # Initialize the last_offset for MasterAgent if it's the first request
                if source not in last_offset:
                    last_offset[source] = {"circuit_data": 0, "misc_data": 0}

                # Query and process circuit_data
                query = SimpleStatement("SELECT * FROM circuit_data")
                rows = session.execute(query)
                circuit_data_list = [dict(row._asdict()) for row in rows]

                # Get unsent circuit data based on last_offset
                current_len_circuit = len(circuit_data_list)
                if last_offset[source]["circuit_data"] < current_len_circuit:
                    circuit_data_to_send = circuit_data_list[last_offset[source]["circuit_data"]:]
                    last_offset[source]["circuit_data"] = current_len_circuit

                    # Convert datetime objects to ISO format strings
                    for data in circuit_data_to_send:
                        if 'timestamp' in data:
                            data['timestamp'] = data['timestamp'].isoformat()

                    final_data["circuit_data"] = circuit_data_to_send
                    data_to_send = True

                # Query and process misc_data
                query = SimpleStatement("SELECT * FROM misc_data")
                rows = session.execute(query)
                misc_data_list = [dict(row._asdict()) for row in rows]

                # Get unsent misc data based on last_offset
                current_len_misc = len(misc_data_list)
                if last_offset[source]["misc_data"] < current_len_misc:
                    misc_data_to_send = misc_data_list[last_offset[source]["misc_data"]:]
                    last_offset[source]["misc_data"] = current_len_misc

                    # Convert datetime objects to ISO format strings
                    for data in misc_data_to_send:
                        if 'timestamp' in data:
                            data['timestamp'] = data['timestamp'].isoformat()

                    final_data["misc_data"] = misc_data_to_send
                    data_to_send = True

                # Send final data back to MasterAgent only if there's new data
                if data_to_send:
                    await websocket.send(json.dumps(final_data))
                    print("MASTER:", json.dumps(final_data))
                else:
                    print("No new data to send to MasterAgent")

            else:
                # Initialize the last_offset if this is the first request for the source
                if source not in last_offset:
                    last_offset[source] = 0

                # Query bus data from Cassandra
                query = SimpleStatement(f"SELECT * FROM bus_data WHERE bus_id='{source}'")
                rows = session.execute(query)
                bus_data_list = [dict(row._asdict()) for row in rows]

                # Determine the range of data to send based on last_offset and the current length of bus_data_list
                current_len = len(bus_data_list)
                if last_offset[source] >= current_len:
                    print(f"All latest data sent for {source}")
                    continue  # Skip further processing for this request

                # Slice the bus data to send only the rows from last_offset to the latest data
                bus_data_to_send = bus_data_list[last_offset[source]:]

                # Convert datetime objects to ISO format strings
                for data in bus_data_to_send:
                    if 'timestamp' in data:
                        data['timestamp'] = data['timestamp'].isoformat()

                # Create a dictionary to hold the final data to be sent
                final_data = {
                                "requestType": "Value",  # Add the requestType to the final data
                                "bus_data": bus_data_to_send
                            }

                # Process connected objects if they exist
                print("connected_objects", connected_objects)
                if connected_objects:
                    connected_object_list = [obj.strip() for obj in connected_objects.split(",")]
                    print("connected_object_list", connected_object_list)
                    connected_object_data = {}

                    for obj in connected_object_list:
                        # Determine the type of object (Line, Transformer, etc.)
                        if obj.startswith("Line."):
                            line_id = obj.split(".")[1].lower()
                            query = SimpleStatement(f"SELECT * FROM line_data WHERE line_id='{line_id}'")
                            line_rows = session.execute(query)
                            line_data_list = [dict(row._asdict()) for row in line_rows]
                            # Slice the data based on last_offset
                            connected_object_data[obj] = line_data_list[last_offset[source]:]

                        elif obj.startswith("Transformer."):
                            transformer_id = obj.split(".")[1].lower()
                            query = SimpleStatement(f"SELECT * FROM transformer_data WHERE transformer_id='{transformer_id}'")
                            transformer_rows = session.execute(query)
                            transformer_data_list = [dict(row._asdict()) for row in transformer_rows]
                            # Slice the data based on last_offset
                            connected_object_data[obj] = transformer_data_list[last_offset[source]:]

                        elif obj.startswith("Generator."):
                            generator_id = obj.split(".")[1].lower()
                            query = SimpleStatement(f"SELECT * FROM generator_data WHERE generator_id='{generator_id}'")
                            generator_rows = session.execute(query)
                            generator_data_list = [dict(row._asdict()) for row in generator_rows]
                            # Slice the data based on last_offset
                            connected_object_data[obj] = generator_data_list[last_offset[source]:]

                        elif obj.startswith("Capacitor."):
                            capacitor_id = obj.split(".")[1].lower()
                            query = SimpleStatement(f"SELECT * FROM capacitor_data WHERE capacitor_id='{capacitor_id}'")
                            capacitor_rows = session.execute(query)
                            capacitor_data_list = [dict(row._asdict()) for row in capacitor_rows]
                            # Slice the data based on last_offset
                            connected_object_data[obj] = capacitor_data_list[last_offset[source]:]

                        elif obj.startswith("Reactor."):
                            reactor_id = obj.split(".")[1].lower()
                            query = SimpleStatement(f"SELECT * FROM reactor_data WHERE reactor_id='{reactor_id}'")
                            reactor_rows = session.execute(query)
                            reactor_data_list = [dict(row._asdict()) for row in reactor_rows]
                            # Slice the data based on last_offset
                            connected_object_data[obj] = reactor_data_list[last_offset[source]:]

                        elif obj.startswith("Load."):
                            load_id = obj.split(".")[1].lower()
                            query = SimpleStatement(f"SELECT * FROM load_data WHERE load_id='{load_id}'")
                            load_rows = session.execute(query)
                            load_data_list = [dict(row._asdict()) for row in load_rows]
                            # Slice the data based on last_offset
                            connected_object_data[obj] = load_data_list[last_offset[source]:]

                    # Convert connected object timestamps to ISO format strings
                    for obj, data_list in connected_object_data.items():
                        for data in data_list:
                            if 'timestamp' in data:
                                data['timestamp'] = data['timestamp'].isoformat()

                    # Add connected object data to the final data dictionary
                    final_data["connected_objects_data"] = connected_object_data

                print("SENT:", json.dumps(final_data), "\n\n")
                # Send the final data (bus data + connected objects data) to the WebSocket client
                await websocket.send(json.dumps(final_data))

                # Update last offset to the current length of the bus data
                last_offset[source] = current_len
                print("last_offset", last_offset, "\n")

        elif request_type == "Communication":
            # Handle the communication message and insert into Cassandra
            await handle_communication_message(message)

        elif request_type == "Acknowledgement":
            success = await handle_acknowledgement_message(message)
            
            if not success:
                # If the request failed, add it to unprocessed_requests with the current timestamp
                # unprocessed_requests[datetime.now()] = message
                pass
            
            # print("\nUR:", len(unprocessed_requests), unprocessed_requests)

        elif request_type == "TriggerFault":
            print("Processing TriggerFault request")

            fault_type = request.get("FaultType")
            fault_object = request.get("FaultObject")
            fault_time = request.get('timestamp')

            if fault_added:
                print("\nFault Already Added")
                print(f"  Fault Type = {fault_type}")
                print(f"  Fault Object = {fault_object}")
                print(f"  Fault Time = {fault_time}")
            else:
                print(f"Triggering fault - Type: {fault_type}, Object: {fault_object}")
                trigger_fault(fault_type)
                fault_added = True

        elif request_type == "ResolveFault":
            print("Processing ResolveFault request")

            fault_type = request.get("faultType")
            fault_object = request.get("FaultObject")

            if fault_added:
                print(f"Resolving fault - Type: {fault_type}, Object: {fault_object}")
                resolve_fault(fault_type)
                fault_added = False
            else:
                print("\nNo Fault Added")

        elif request_type == "Control":
            print("Processing Control request")

            # Get parameters from the request
            control_pause = request.get("controlPause")
            timestamp = request.get("timestamp")
            source = request.get("Source")

            # Check if the control_pause parameter is provided
            if control_pause is not None:
                if control_pause:
                    set_pause(True)  # Pause the simulation
                    print(f"Simulation paused by {source} at {timestamp}.")
                else:
                    set_pause(False)  # Resume the simulation
                    print(f"Simulation resumed by {source} at {timestamp}.")
            else:
                print("Invalid control_pause parameter. Please provide a valid value.")
            

def disableObject(disable_object):
    dss.Circuit.Disable(disable_object)
    print(f"Disabled fault object: {disable_object}")

def enableObject(enable_object):
    # Enable the specified object in the DSS circuit
    dss.Circuit.Enable(enable_object)
    print(f"Enabled fault object: {enable_object}")


def triggerLineFault(fault_type):

    global fault_object
    global total_seconds

    # Randomly arrange the phases
    phases_list = ['A', 'B', 'C']
    random.shuffle(phases_list)

    # Mapping phase letters to numbers
    phase_map = {'A': '1', 'B': '2', 'C': '3'}

    # Prepare the command based on the fault type
    if fault_type == "SLG":
        phase = phases_list[0]  # Single phase for SLG
        phase_number = phase_map[phase]
        command = f"New Fault.SLG-{phase} bus1={fault_object}.{phase_number} phases=1 ontime={total_seconds} r=0.001 temporary=yes"

    elif fault_type == "LL":
        phase1, phase2 = phases_list[:2]  # Two phases for LL
        phase_number1 = phase_map[phase1]
        phase_number2 = phase_map[phase2]
        command = f"New Fault.LL-{phase2}{phase1} bus1={fault_object}.{phase_number2} bus2={fault_object}.{phase_number1} phases=1 ontime={total_seconds} r=0.001 temporary=yes"

    elif fault_type == "DLG":
        phase1, phase2 = phases_list[:2]  # Two phases for DLG
        phase_number1 = phase_map[phase1]
        phase_number2 = phase_map[phase2]
        command = f"New Fault.DLG-{phase2}{phase1} bus1={fault_object}.{phase_number2}.{phase_number1} phases=2 ontime={total_seconds} r=0.001 temporary=yes"

    elif fault_type == "TLG":
        phase1, phase2, phase3 = phases_list  # Three phases for TLG
        phase_number1 = phase_map[phase1]
        phase_number2 = phase_map[phase2]
        phase_number3 = phase_map[phase3]
        command = f"New Fault.TLG-{phase3}{phase2}{phase1} bus1={fault_object}.{phase_number3}.{phase_number2}.{phase_number1} bus2={fault_object}.0 phases=3 ontime={total_seconds} r=0.001 temporary=yes"

    elif fault_type == "LLL":
        phase1, phase2, phase3 = phases_list  # Three phases for TLL
        phase_number1 = phase_map[phase1]
        phase_number2 = phase_map[phase2]
        phase_number3 = phase_map[phase3]
        command = f"New Fault.TLL-{phase3}{phase2}{phase1} bus1={fault_object}.{phase_number3}.{phase_number2} bus2={fault_object}.{phase_number1} phases=2 ontime={total_seconds} r=0.001 temporary=yes"

    elif fault_type == "OC":
        # Call the disableObject function directly for OC (Overcurrent) faults
        disableObject("Line.Line4_5")
        return  # No further action needed

    else:
        print("Unknown fault type.")
        return  # No action for unknown fault types

    # Execute the command using dss.Text.Command()
    dss.Text.Command(command)
    print(f"Executed command: {command}")

def trigger_fault(generate_fault):
    global fault_added
    global fault_object
    global total_seconds
    global adjusted_frequency
    global num_bus

    if not fault_added:
        if generate_fault == "Over-Frequency":
            adjusted_frequency = frequency + 1  # Over-frequency condition
            print(f"Over-Frequency condition created at {total_seconds} seconds\n")
        
        elif generate_fault == "Under-Frequency":
            adjusted_frequency = frequency - 1  # Under-frequency condition
            print(f"Under-Frequency condition created at {total_seconds} seconds\n Hz")

        elif generate_fault in ["SLG", "DLG", "TLG", "LL", "LLL", "OC"]:
            triggerLineFault(generate_fault)
            print(f"{generate_fault} Fault created at time={total_seconds} seconds.\n")
        
        elif generate_fault == "Over-Load":
            # Randomly select a bus number from 1 to num_bus
            random_bus_number = random.randint(1, num_bus)
            
            # Construct the bus name
            bus_name = f"Bus{random_bus_number}"
            
            # Execute the command
            dss.Text.Command(f'New Load.OverLoad Bus1={bus_name} Phases=3 Conn=wye kV=100 kW=400 kvar=0')

            fault_object = bus_name
            
            # Print the result
            print(f"Overload created at time={total_seconds} seconds.")
            print(f"Load Name: Load.OverLoad, kW Rating: 400, Bus Name: {bus_name}")
        
        elif generate_fault == "Under-Voltage":
            transformers = dss.Transformers
            transformers.First()

            while True:
                transformers.Wdg(1)  
                transformers.Tap(1.3)
                if not transformers.Next():
                    break

            print(f"Under-Voltage condition created at time={total_seconds} seconds.\n")

        elif generate_fault == "Over-Voltage":
            transformers = dss.Transformers
            transformers.First()

            while True:
                transformers.Wdg(2)  
                transformers.Tap(1.3)
                if not transformers.Next():
                    break

            print(f"Over-Voltage condition created at time={total_seconds} seconds.\n")

        elif generate_fault == "Reactive-Over-Load":
            # Randomly choose two different numbers from 1 to num_bus
            first_bus_id = random.randint(1, num_bus)
            second_bus_id = random.randint(1, num_bus)
            
            # Ensure the two bus IDs are different
            while first_bus_id == second_bus_id:
                second_bus_id = random.randint(1, num_bus)
            
            # Construct the bus IDs (e.g., 1 -> Bus1, 5 -> Bus5)
            first_bus = f'Bus{first_bus_id}'
            second_bus = f'Bus{second_bus_id}'
            
            # Execute the OpenDSS command with the randomly selected bus IDs
            dss.Text.Command(f'New Reactor.ReactiveLoad bus1={first_bus} bus2={second_bus} phases=1 kV=230 kvar=300000 conn=wye R=5 X=5000')
            print(f"Reactive Power Unstable condition created between {first_bus} and {second_bus} at time={total_seconds} seconds.\n")
            
            # Update fault_object to the first random bus ID
            fault_object = first_bus


        elif generate_fault == "Under-Load":
            print("Excess power generated, reduce generator output.\n")

            # Get the total number of loads
            load_count = dss.Loads.Count()

            if load_count > 0:
                # List to hold all load names
                load_names = []

                # Iterate over all loads and collect their names
                for _ in range(load_count):
                    load_name = dss.Loads.Name()  # Get the name of the current load
                    load_names.append(load_name)
                    
                    if not dss.Loads.Next():
                        break
                
                # Randomly select one load from the list
                selected_load = random.choice(load_names)
                
                # Call disableObject with the selected load
                disableObject(f"Load.{selected_load}")
                
                # Update faultObject with the selected load
                fault_object = f"Load.{selected_load}"
                print(f"Under-Load condition triggered for {fault_object}.\n")


        elif generate_fault == "Transformer-Failure":
            print("Excess generation detected, reduce generator output power.\n")

        elif generate_fault == "Under Generation":
            print("Under generation detected, increase generator output power.\n")

def resolve_fault(resolve_stability):

    global fault_added
    global fault_object
    global total_seconds
    global adjusted_frequency

    if fault_added:
        if resolve_stability == "Over-Frequency" or resolve_stability == "Under-Frequency":
            adjusted_frequency = 50  # Reset the frequency back to 50 Hz
            print(f"Frequency reset to {adjusted_frequency} Hz after resolving {resolve_stability} condition.\n")
        
        elif resolve_stability in ["SLG", "DLG", "TLG", "LL", "LLL"]:
            disableObject(f"Line.{fault_object}")
            print(f"{resolve_stability} Fault resolved at time={total_seconds} seconds.\n")

        elif resolve_stability == "OC":
            enableObject(f"Line.{fault_object}")
            print(f"OC Fault resolved at time={total_seconds} seconds.\n")

        elif resolve_stability == "Under-Load":
            print("Excess power generated, reduce generator output.\n")

            # Call the enableObject function with the faultObject as the parameter
            enableObject(fault_object)

        
        elif resolve_stability == "Over-Load":
            # Initialize the loads collection
            dss.Loads.First()

            # Find the "OverLoad" load and get its kW rating
            overload_kw = None
            load_count = dss.Loads.Count()  # Get the total number of loads

            if load_count > 0:
                for _ in range(load_count):
                    load_name = dss.Loads.Name()  # Get the name of the current load
                    print("LOAD:", load_name)
                    if load_name == "OverLoad".lower():
                        overload_kw = dss.Loads.kW()  # Get the kW rating for the "OverLoad"
                        break
                    if not dss.Loads.Next():
                        break

            if overload_kw is not None:
                # Decrease the kW rating by dividing it by 10
                new_kw_rating = overload_kw / 10
                dss.Text.Command(f'Edit Load.OverLoad kW={new_kw_rating}')
                print(f"Overload resolved by setting new kW rating to {new_kw_rating} at time={total_seconds} seconds.\n")

                # Check the number of capacitors and determine if we need to use "New" or "Edit" command
                current_capacitor_count = dss.Capacitors.Count()

                if current_capacitor_count > capacitor_count:
                    # Use "Edit" command if the number of capacitors has increased
                    dss.Capacitors.First()
                    while True:
                        capacitor_name = dss.Capacitors.Name()
                        if capacitor_name == "OverLoadControlCapacitor".lower():
                            current_kvar = dss.Capacitors.kvar()
                            new_kvar = current_kvar + 10  # Increase kvar rating by 10
                            dss.Text.Command(f'Edit Capacitor.OverLoadControlCapacitor kvar={new_kvar}')
                            print(f"Updated existing capacitor kvar to {new_kvar} at time={total_seconds} seconds.\n")
                            break
                        if not dss.Capacitors.Next():
                            break
                else:
                    # Use "New" command if no capacitor has been added
                    dss.Text.Command(f'New Capacitor.OverLoadControlCapacitor bus1={fault_object} phases=3 kvar=40')
                    print(f"Added new capacitor with kvar=40 at time={total_seconds} seconds.\n")
            else:
                print("Load 'OverLoad' not found or unable to retrieve kW rating.\n")

        elif resolve_stability == "Under-Voltage":
            transformers = dss.Transformers
            transformers.First()

            while True:
                # Get the current tap number
                transformers.Wdg(2)
                current_tap = transformers.Tap()

                # Set the new tap value by increasing it by 0.1
                new_tap = current_tap + 0.1
                transformers.Tap(new_tap)

                # Proceed to the next transformer
                if not transformers.Next():
                    break

            print(f"Under-Voltage condition created at time={total_seconds} seconds.\n")

        elif resolve_stability == "Over-Voltage":
            transformers = dss.Transformers
            transformers.First()

            while True:
                # Get the current tap number
                transformers.Wdg(1)
                current_tap = transformers.Tap()

                # Set the new tap value by increasing it by 0.1
                new_tap = current_tap + 0.1
                transformers.Tap(new_tap)

                # Proceed to the next transformer
                if not transformers.Next():
                    break

            print(f"Over-Voltage condition created at time={total_seconds} seconds.\n")

        
        elif resolve_stability == "Reactive-Over-Load":
            # Get the current number of capacitors
            current_capacitor_count = dss.Capacitors.Count()
            print("Cap Count:", current_capacitor_count, capacitor_count)
            if current_capacitor_count > capacitor_count:
                # If the number of capacitors has increased, use "Edit" command
                # Find the capacitor by name and get its current kvar
                dss.Capacitors.First()
                while True:
                    capacitor_name = dss.Capacitors.Name()
                    if capacitor_name == "ReactiveControlCapacitor":
                        current_kvar = dss.Capacitors.kvar()
                        new_kvar = current_kvar + 350  # Increase kvar rating by a factor of 10
                        dss.Text.Command(f'Edit Capacitor.ReactiveControlCapacitor kvar={new_kvar}')
                        print(f"Reactive Power Unstable condition resolved by updating existing capacitor kvar to {new_kvar} at time={total_seconds} seconds.\n")
                        break
                    if not dss.Capacitors.Next():
                        break
            else:
                # If the number of capacitors has not increased, use "New" command
                dss.Text.Command('New Capacitor.ReactiveControlCapacitor bus1=Bus5 phases=3 kvar=2000 kv=230')
                print(f"Reactive Power Unstable condition resolved by adding a new capacitor at time={total_seconds} seconds.\n")
        
        elif resolve_stability == "Transformer-Failure":
            print("Generator output power reduced.\n")
        
        elif resolve_stability == "Under-Generation":
            print("Generator output power increased.\n")


async def run_open_dss_simulation():
    MasterFile = os.path.join("/home/ts_yeswanth/Desktop/OpenDSS/", 'i9.dss')
    dss.Command(f'Redirect {MasterFile}')

    stepsize = 5  # 1 second step size
    duration = 50  # Run for 20 seconds
    start_time = dt.datetime(2021, 1, 1)
    times = [start_time + dt.timedelta(seconds=i) for i in range(duration)]

    global total_seconds
    global capacitor_count
    global frequency

    frequency = 50

    current_date = dt.datetime.now().date()

    # Initialize pause_event as not set
    pause_event.clear()

    # def create_fault(seconds):
    #     nonlocal fault_added
    #     if not fault_added:
    #         dss.Text.Command(f'new Fault.SLG-A bus1=Bus1.1 phases=1 ontime={seconds} r=0.001 temporary=yes')
    #         fault_added = True
    #         print(f"Fault added successfully at time={seconds} secs.")

    # # Function to create an unstable grid condition by adding a heavy load
    # def create_overload(seconds):
    #     nonlocal fault_added
    #     if not fault_added:
    #         dss.Text.Command(f'New Load.InjectionLoad Bus1=Bus4 Phases=3 Conn=wye kV=10 kW=400 kvar=0')
    #         fault_added = True
    #         print(f"Injection load added successfully at time={seconds} seconds to create instability.")

    # def create_undervoltage(seconds):
    #     nonlocal fault_added
    #     if not fault_added:
    #          # dss.Text.Command('New Capacitor.C1 bus1=Bus4 phases=3 kvar=60 kv=10')
    #         transformers = dss.Transformers

    #         # Set the first transformer as active
    #         transformers.First()

    #         # Iterate through all transformers
    #         while True:
    #             transformer_name = transformers.Name()  # Get the name of the current transformer
    #             num_windings = transformers.NumWindings()  # Get the number of windings for the transformer
            
    #             transformers.Wdg(1)  # Set the active winding
    #             tap = transformers.Tap(1.13)  # Get the tap setting for the active winding

    #             # Move to the next transformer, break if there are no more
    #             if not transformers.Next():
    #                 break

    #         fault_added = True
    #         print(f"Overvoltage Condition created successfully at time={seconds} seconds to create instability.")

    for step, current_time in enumerate(times):

        # Check if control_pause is True and pause if necessary
        if control_pause:
            print("Simulation paused. Waiting for control_pause to be False...")
            await pause_event.wait()  # Wait until the event is set

        await asyncio.sleep(stepsize)  # Use asyncio.sleep to allow concurrency
        dss.Solution.Solve()

        total_seconds = int(round(dss.Solution.Seconds()))
        hours = int(total_seconds // 3600)
        minutes = int((total_seconds % 3600) // 60)
        seconds = int(total_seconds % 60)

        if seconds >= 60:
            minutes += seconds // 60
            seconds = seconds % 60
        if minutes >= 60:
            hours += minutes // 60
            minutes = minutes % 60

        timestamp = dt.datetime.combine(current_date, dt.time(hours, minutes, seconds))

        print(f"Simulation Time: {hours} hours, {minutes} minutes, {seconds} seconds")
        print("=" * 40)

        # generate_fault = "Under-Frequency"
        # if seconds == 2:
        #     trigger_fault(seconds, generate_fault)

        # if seconds == 4:  # Example resolution trigger
        #     resolve_fault(seconds, generate_fault)

        # trigger_fault = True if (seconds == 2) else False
        # if trigger_fault and not fault_added:
        #     create_fault(seconds)

        # # trigger_undervoltage = True if seconds == 2 else False
        # # if trigger_undervoltage and not fault_added:
        # #     create_undervoltage(seconds)  # Add the heavy load to the circuit

        # #Resolving Unstable Conditions Triggers
        # resolve_fault = True if (seconds == 2) else False
        # if resolve_fault and not fault_added:
        #     resolve_fault(seconds)

        # # if seconds == 4 - 1:
        # #     dss.Text.Command(f'edit Load.InjectionLoad kW=4')
        # #     dss.Text.Command(f'New Capacitor.C1 bus1=Bus4 phases=3 kvar=40')
        # #     print("Corrective Actions: Capacitor Added, Load Decreased")

        # if seconds == 4 - 1:
        #     # dss.Text.Command('New Capacitor.C1 bus1=Bus4 phases=3 kvar=60 kv=10')
        #     transformers = dss.Transformers

        #     # Set the first transformer as active
        #     transformers.First()

        #     # Iterate through all transformers
        #     while True:
        #         transformer_name = transformers.Name()  # Get the name of the current transformer
        #         num_windings = transformers.NumWindings()  # Get the number of windings for the transformer
            
        #         transformers.Wdg(1)  # Set the active winding
        #         tap = transformers.Tap(1.13)  # Get the tap setting for the active winding

        #         # Move to the next transformer, break if there are no more
        #         if not transformers.Next():
        #             break

        #     print("Corrective Actions: Capacitor Added, Load Decreased")

        # # if seconds == 3:
        # #     dss.Circuit.Disable("Line.Line4_5")
        # #     fault_added = False
        # #     print("Fault cleared and ready to add again.")

        
        loss = dss.Circuit.AllElementLosses()
        print("LOSS:", len(loss), loss)
        frequency = dss.Solution.Frequency()
        if frequency != adjusted_frequency:
            frequency = adjusted_frequency
        # Store the data in the database
        session.execute(
            """
            INSERT INTO circuit_data (circuit_name, timestamp, real_pow_kW, reac_pow_kVar, freq_hz)
            VALUES (%s, %s, %s, %s, %s)
            """,
            ('i9_circuit', timestamp, loss[0], loss[1], frequency)
        )

        # session.execute(
        #     """
        #     INSERT INTO circuit_data (circuit_name, timestamp, real_pow_kW, reac_pow_kVar, freq_hz)
        #     VALUES (%s, %s, %s, %s, %s)
        #     """,
        #     ('i9_circuit', timestamp, loss[0], loss[1] / 1000, frequency)
        # )

        bus_names = dss.Circuit.AllBusNames()
        for bus in bus_names:
            dss.Circuit.SetActiveBus(bus)
            voltages = dss.Bus.VMagAngle()
            if len(voltages) >= 6:
                session.execute(
                    """
                    INSERT INTO bus_data (bus_id, timestamp, va_mag_kv, va_ang_deg, vb_mag_kv, vb_ang_deg, vc_mag_kv, vc_ang_deg)
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (bus,
                    timestamp,
                    voltages[0] / 1000, voltages[1],
                    voltages[2] / 1000, voltages[3],
                    voltages[4] / 1000, voltages[5])
                )

        # Dictionary to track if data for each line has been processed
        processed_lines = {name: False for name in dss.Lines.AllNames()}

        # Initialize to the first line object
        dss.Lines.First()

        while True:
            line_name = dss.Lines.Name()
            currents = dss.CktElement.CurrentsMagAng()
            
            # Insert the current data
            session.execute(
                """
                INSERT INTO line_data (line_id, timestamp, ia_mag_A, ia_ang_deg, ib_mag_A, ib_ang_deg, ic_mag_A, ic_ang_deg, zero_seq_kv, pos_seq_kv, neg_seq_kv)
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                """,
                (line_name, timestamp, currents[0], currents[1], currents[2], currents[3], currents[4], currents[5], None, None, None)
            )

            # Get sequence voltages
            seq_voltages = dss.CktElement.CplxSeqVoltages()
            zero_seq_kv = seq_voltages[0] / 1000
            pos_seq_kv = seq_voltages[2] / 1000
            neg_seq_kv = seq_voltages[4] / 1000

            # Update the line data with sequence voltages
            session.execute(
                """
                UPDATE line_data
                SET zero_seq_kv = %s, pos_seq_kv = %s, neg_seq_kv = %s
                WHERE line_id = %s AND timestamp = %s
                """,
                (zero_seq_kv, pos_seq_kv, neg_seq_kv, line_name, timestamp)
            )

            # Mark the line as processed
            processed_lines[line_name] = True

            # Move to the next line; if there are no more lines, exit the loop
            if not dss.Lines.Next() > 0:
                break

        # Check for lines that were not processed and update them with zeros
        for line_name, processed in processed_lines.items():
            if not processed:
                print(f"Missing data for line {line_name}, updating with zeros.")
                session.execute(
                    """
                    INSERT INTO line_data (line_id, timestamp, ia_mag_A, ia_ang_deg, ib_mag_A, ib_ang_deg, ic_mag_A, ic_ang_deg, zero_seq_kv, pos_seq_kv, neg_seq_kv)
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (line_name, timestamp, 0, 0, 0, 0, 0, 0, 0, 0, 0)
                )

        # Record Generator Data
        dss.Generators.First()
        generator_index = 0
        
        while True:
            generator_name = dss.Generators.Name()  # Get the name of the current generator
            power_factor = dss.Generators.PF()  # Get the power factor of the current generator
            kva_rated = dss.Generators.kVARated()  # kVA rating of the generator

            # kw_output and kvar_output are taken directly from the loss array
            kw_output = loss[2 + generator_index * 2] if generator_index < len(loss) // 2 else 0
            kvar_output = loss[2 + generator_index * 2 + 1] if generator_index < len(loss) // 2 else 0

            # Insert generator data into Cassandra
            session.execute(
                """
                INSERT INTO generator_data (generator_id, timestamp, kva_rated, power_factor, kw_output, kvar_output)
                VALUES (%s, %s, %s, %s, %s, %s)
                """,
                (generator_name, timestamp, kva_rated, power_factor, kw_output, kvar_output)
            )

            generator_index += 1

            if not dss.Generators.Next() > 0:
                break
        
        dss.Transformers.First()
        transformer_index = 0  # Start with transformer 1

        while True:
            transformer_name = dss.Transformers.Name()  # Get the name of the current transformer

            # Get the number of windings and their kVA ratings
            num_windings = dss.Transformers.NumWindings()
            winding_kva = []
            for i in range(num_windings):
                dss.Transformers.Wdg(i + 1)  # Set the active winding
                kva = dss.Transformers.kVA()  # Get the kVA rating for the active winding
                winding_kva.append(kva)

            # Extract kw and kvar output from loss array based on transformer index
            kw_output = loss[20 + transformer_index * 2] if transformer_index * 2 < len(loss) else 0
            kvar_output = loss[21 + transformer_index * 2] if transformer_index * 2 + 1 < len(loss) else 0


            # Insert transformer data into Cassandra
            session.execute(
                """
                INSERT INTO transformer_data (transformer_id, timestamp, wdg1_kva, wdg2_kva, kw_output, kvar_output)
                VALUES (%s, %s, %s, %s, %s, %s)
                """,
                (transformer_name, timestamp, winding_kva[0], winding_kva[1], kw_output, kvar_output)
            )

            transformer_index += 1  # Move to the next transformer

            # Move to the next transformer, break if there are no more
            if not dss.Transformers.Next() > 0:
                break
        
        if seconds==1:
            load_count = dss.Loads.Count()

        # Initialize the loads collection and start processing
        if load_count > 0:
            dss.Loads.First()

            # Loop through the number of loads
            for load_index in range(load_count):
                load_name = dss.Loads.Name()  # Get the name of the current load
                kv_rated = dss.Loads.kV()  # Get the kV rating for the active load
                kw_rated = dss.Loads.kW()  # Get the kW rating for the active load
                kvar_rated = dss.Loads.kvar()  # Get the kvar rating for the active load

                # Extract kw and kvar output from the loss array based on load index
                kw_output = loss[26 + load_index * 2] if 26 + load_index * 2 < len(loss) else 0
                kvar_output = loss[27 + load_index * 2] if 27 + load_index * 2 < len(loss) else 0

                # Insert load data into Cassandra
                session.execute(
                    """
                    INSERT INTO load_data (load_id, timestamp, kv_rated, kw_rated, kvar_rated, kw_output, kvar_output)
                    VALUES (%s, %s, %s, %s, %s, %s, %s)
                    """,
                    (load_name, timestamp, kv_rated, kw_rated, kvar_rated, kw_output, kvar_output)
                )

                # Move to the next load, break if there are no more
                if not dss.Loads.Next() > 0:
                    break

        # Check if seconds == 1 to start processing capacitors
        if seconds == 1:
            # Get the count of capacitor elements
            capacitor_count = dss.Capacitors.Count()

        # Initialize the capacitors collection and start processing
        if capacitor_count > 0:
            dss.Capacitors.First()

            # Loop through the number of capacitors
            for capacitor_index in range(capacitor_count):
                capacitor_name = dss.Capacitors.Name()  # Get the name of the current capacitor
                kvar_rated = dss.Capacitors.kvar()  # Total bank KVAR for the active capacitor

                # Extract kw and kvar output from the loss array based on capacitor index
                kw_output = loss[32 + capacitor_index * 2] if 32 + capacitor_index * 2 < len(loss) else 0
                kvar_output = loss[33 + capacitor_index * 2] if 33 + capacitor_index * 2 < len(loss) else 0

                # Insert capacitor data into Cassandra
                session.execute(
                    """
                    INSERT INTO capacitor_data (capacitor_id, timestamp, kvar_rated, kw_output, kvar_output)
                    VALUES (%s, %s, %s, %s, %s)
                    """,
                    (capacitor_name, timestamp, kvar_rated, kw_output, kvar_output)
                )

                # Move to the next capacitor, break if there are no more
                if not dss.Capacitors.Next() > 0:
                    break
        
        # Check if seconds == 1 to start processing reactors
        if seconds == 1:
            # Get the count of reactor elements
            reactor_count = dss.Reactors.Count()
        # Initialize the reactors collection and start processing
        if reactor_count > 0:
            dss.Reactors.First()

            # Loop through the number of reactors
            for reactor_index in range(reactor_count):
                reactor_name = dss.Reactors.Name()  # Get the name of the current reactor
                kvar_rated = dss.Reactors.kvar()  # Reactive power rating for the active reactor

                # Extract kw and kvar output from the loss array based on reactor index
                kw_output = loss[32] if reactor_index == 0 else 0
                kvar_output = loss[31] if reactor_index == 0 else 0

                # Insert reactor data into Cassandra
                session.execute(
                    """
                    INSERT INTO reactor_data (reactor_id, timestamp, kvar_rated, kw_output, kvar_output)
                    VALUES (%s, %s, %s, %s, %s)
                    """,
                    (reactor_name, timestamp, kvar_rated, kw_output, kvar_output)
                )

                # Move to the next reactor, break if there are no more
                if not dss.Reactors.Next() > 0:
                    break

        
        # Process Capacitors
        current_capacitor_count = dss.Capacitors.Count()
        print("Capacitor Count:", capacitor_count, current_capacitor_count)
        if current_capacitor_count > capacitor_count:
            
            for idx in range(capacitor_count + 1, current_capacitor_count + 1):
                dss.Capacitors.Idx(idx)
                capacitor_name = dss.Capacitors.Name()
                kv = dss.Capacitors.kV()
                kvar = dss.Capacitors.kvar()
                
                # Determine kw and kvar output for the capacitor
                kw_output = loss[32] if len(loss) == 34  else 0
                kvar_output = loss[33] if len(loss) == 34 else 0
                
                # Insert capacitor data into Cassandra
                session.execute(
                    """
                    INSERT INTO misc_data (misc_id, timestamp, kv_rated, kw_rated, kvar_rated, kw_output, kvar_output)
                    VALUES (%s, %s, %s, %s, %s, %s, %s)
                    """,
                    (capacitor_name, timestamp, kv, 0, kvar, kw_output, kvar_output)
                )
                
                # Move to the next load
                if not dss.Capacitors.Next() > 0:
                    break

        # Process Reactors
        current_reactor_count = dss.Reactors.Count()
        print("Reactor Count:", reactor_count, current_reactor_count)
        if current_reactor_count > reactor_count:
            
            for idx in range(reactor_count + 1, current_reactor_count + 1):
                dss.Reactors.Idx(idx)
                reactor_name = dss.Reactors.Name()
                kv = dss.Reactors.kV()
                kvar = dss.Reactors.kvar()
                
                # Determine kw and kvar output for the reactor
                kw_output = loss[32] if len(loss) == 34 else 0
                kvar_output = loss[31] if len(loss) == 34 else 0
                
                # Insert reactor data into Cassandra
                session.execute(
                    """
                    INSERT INTO misc_data (misc_id, timestamp, kv_rated, kw_rated, kvar_rated, kw_output, kvar_output)
                    VALUES (%s, %s, %s, %s, %s, %s, %s)
                    """,
                    (reactor_name, timestamp, kv, 0, kvar, kw_output, kvar_output)
                )
                
                # Move to the next load
                if not dss.Reactors.Next() > 0:
                    break

        # Process Loads
        current_load_count = dss.Loads.Count()
        print("Load Count:", load_count, current_load_count)
        if current_load_count > load_count:
            
            for idx in range(load_count + 1, current_load_count + 1):
                dss.Loads.Idx(idx)
                load_name = dss.Loads.Name()
                kv = dss.Loads.kV()
                kVABase = dss.Loads.kVABase()
                kW = dss.Loads.kW()
                kvar = dss.Loads.kvar()
                
                # Determine kw and kvar output for the load
                kw_output = loss[32] if len(loss) == 34 else 0
                kvar_output = loss[33] if len(loss) == 34 else 0
                
                # Insert load data into Cassandra
                session.execute(
                    """
                    INSERT INTO misc_data (misc_id, timestamp, kv_rated, kw_rated, kvar_rated, kw_output, kvar_output)
                    VALUES (%s, %s, %s, %s, %s, %s, %s)
                    """,
                    (load_name, timestamp, kv, kW, kvar, kw_output, kvar_output)
                )
                
                # Move to the next load
                if not dss.Loads.Next() > 0:
                    break


        print("-" * 40)

async def main():
    start_server = websockets.serve(data_server, '0.0.0.0', 8765)
    await start_server

    # Create and start the simulation and reprocessing tasks
    simulation_task = asyncio.create_task(run_open_dss_simulation())
    # reprocessing_task = asyncio.create_task(reprocess_unprocessed_requests())
    
    # Run the server indefinitely
    await asyncio.sleep(float('inf'))

if __name__ == "__main__":
    asyncio.run(main())