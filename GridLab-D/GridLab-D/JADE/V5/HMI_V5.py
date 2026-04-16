import asyncio
import websockets
import json
from datetime import datetime
import tkinter as tk
from tkinter import ttk

# Global variables to trigger resolves
triggerFaultResolve = False
triggerGridResolve = False

# Function to be called when the "Send MasterAgent" button is pressed
def on_master_send_button_click():
    global triggerGridResolve
    triggerGridResolve = True
    print("Grid Resolve Trigger set to", triggerGridResolve)

# Function to be called when the "Send NodeAgent" button is pressed
def on_node_send_button_click():
    global triggerFaultResolve
    triggerFaultResolve = True
    print("Fault Resolve Trigger set to", triggerFaultResolve)

async def faultResolve(websocket, fault_type, fault_object, trip_relay, source):
    timestamp = datetime.now().strftime('%Y-%m-%d %H:%M:%S.%f')[:-3]  # Accurate up to milliseconds
    
    fault_info = {
        "requestType": "ResolveFault",
        "Timestamp": timestamp,
        "FaultType": fault_type,
        "FaultObject": fault_object,
        "TripRelay": trip_relay,
        "Source": source
    }
    
    await websocket.send(json.dumps(fault_info))
    print("\nDEBUG: Sent fault info:", json.dumps(fault_info))

async def gridResolve(websocket, unstable_type, balanceGrid, source):
    timestamp = datetime.now().strftime('%Y-%m-%d %H:%M:%S.%f')[:-3]  # Accurate up to milliseconds
    
    grid_info = {
        "requestType": "StabilizeGrid",
        "timestamp": timestamp,
        "balanceGrid": balanceGrid,
        "unstabilityCause": unstable_type,
        "source": source
    }
    
    await websocket.send(json.dumps(grid_info))
    print("\nDEBUG: Sent grid resolve info:", json.dumps(grid_info))

async def data_server(websocket, path):
    global triggerFaultResolve, triggerGridResolve
    
    async for message in websocket:
        try:
            data = json.loads(message)
            request_type = data.get("requestType")

            if request_type == "Value":
                bus_id = data.get("BusID")
                bus_data = data.get("BusData")
                source = data.get("Source")
                timestamp = data.get("timestamp")

                if source == "MasterAgent":
                    print(f"\n[From MasterAgent] Value Message:\n"
                          f"BusID: {bus_id}\n"
                          f"Source: {source}\n"
                          f"Timestamp: {timestamp}\n"
                          f"Bus Data:\n{bus_data}\n")
                    
                    # Check if triggerGridResolve is True
                    if triggerGridResolve:
                        print("Grid Resolve Trigger activated:", triggerGridResolve)
                        triggerGridResolve = False  # Reset the trigger
                        await gridResolve(websocket, selected_master_type.get(), True, "S-ZMA")

                elif source.startswith("NodeAgent"):
                    print(f"\n[From {source}] Value Message:\n"
                          f"BusID: {bus_id}\n"
                          f"Source: {source}\n"
                          f"Timestamp: {timestamp}\n"
                          f"Bus Data:\n{bus_data}\n")
                    
                    # Check if triggerFaultResolve is True
                    if triggerFaultResolve:
                        print("Fault Resolve Trigger activated:", triggerFaultResolve)
                        triggerFaultResolve = False  # Reset the trigger
                        await faultResolve(websocket, selected_node_type.get(), selected_line_object.get(), True, selected_source.get())

                else:
                    print(f"\n[Unhandled Source] Value Message:\n"
                          f"BusID: {bus_id}\n"
                          f"Source: {source}\n"
                          f"Timestamp: {timestamp}\n"
                          f"Bus Data:\n{bus_data}\n")

            else:
                print(f"DEBUG: Unhandled requestType: {request_type}")

        except json.JSONDecodeError as e:
            print(f"ERROR: Failed to decode JSON message: {e}")
        except Exception as e:
            print(f"ERROR: An unexpected error occurred: {e}")

async def main():
    start_server = websockets.serve(data_server, '0.0.0.0', 8765)
    await start_server
    await asyncio.Future()  # This will keep the server running

# Setting up the UI
def setup_ui():
    root = tk.Tk()
    root.title("Fault Trigger UI")

    # S-ZMA Section
    szma_frame = ttk.LabelFrame(root, text="S-ZMA")
    szma_frame.pack(fill="both", expand="yes", padx=10, pady=10)

    # Dropdown for MasterAgent types
    ttk.Label(szma_frame, text="Select Grid Fault Type:").pack(pady=10)
    global selected_master_type
    selected_master_type = tk.StringVar()
    master_type_dropdown = ttk.Combobox(szma_frame, textvariable=selected_master_type)
    master_type_dropdown['values'] = ("Under-Voltage", "Over-Voltage", "Under-Frequency", "Over-Frequency", "Reactive-Over-Load", "Under-Load", "Over-Load")
    master_type_dropdown.current(1)  # Default to "Over-Voltage"
    master_type_dropdown.pack(pady=10)

    # Send button for S-ZMA
    send_master_button = ttk.Button(szma_frame, text="Send MasterAgent", command=on_master_send_button_click)
    send_master_button.pack(pady=20)

    # RPA Section
    rpa_frame = ttk.LabelFrame(root, text="RPA")
    rpa_frame.pack(fill="both", expand="yes", padx=10, pady=10)

    # Dropdown for NodeAgent fault types
    ttk.Label(rpa_frame, text="Select Line Fault Type:").pack(pady=10)
    global selected_node_type
    selected_node_type = tk.StringVar()
    node_type_dropdown = ttk.Combobox(rpa_frame, textvariable=selected_node_type)
    node_type_dropdown['values'] = ("SLG", "DLG", "TLG", "LL", "LLL", "OC")
    node_type_dropdown.current(0)  # Default to "SLG"
    node_type_dropdown.pack(pady=10)

    # Dropdown for Line Objects
    ttk.Label(rpa_frame, text="Select Line Object:").pack(pady=10)
    global selected_line_object
    selected_line_object = tk.StringVar()
    line_object_dropdown = ttk.Combobox(rpa_frame, textvariable=selected_line_object)
    line_object_dropdown['values'] = ("Line4_5", "Line4_6", "Line5_7", "Line6_9", "Line7_8", "Line8_9")
    line_object_dropdown.current(0)  # Default to "Line4_5"
    line_object_dropdown.pack(pady=10)

    # Dropdown for Sources
    ttk.Label(rpa_frame, text="Select Source:").pack(pady=10)
    global selected_source
    selected_source = tk.StringVar()
    source_dropdown = ttk.Combobox(rpa_frame, textvariable=selected_source)
    source_dropdown['values'] = [f"RPA-{i}" for i in range(1, 10)]
    source_dropdown.current(0)  # Default to "RPA-1"
    source_dropdown.pack(pady=10)

    # Send button for RPA
    send_node_button = ttk.Button(rpa_frame, text="Send NodeAgent", command=on_node_send_button_click)
    send_node_button.pack(pady=20)

    # Start the Tkinter event loop
    root.mainloop()

if __name__ == "__main__":
    # Run the UI in a separate thread
    import threading
    ui_thread = threading.Thread(target=setup_ui)
    ui_thread.start()

    # Run the websocket server in the main thread
    asyncio.run(main())
