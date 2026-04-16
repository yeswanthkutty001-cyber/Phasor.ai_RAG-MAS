import os
import datetime as dt
import opendssdirect as dss
import logging

# Configuration for logging
LOG_FILE = 'logfile.txt'

# Function to clear the log file
def clear_log_file(filename):
    with open(filename, 'w') as file:
        file.write('')  # Write an empty string to clear the file

# Clear the log file at the start
clear_log_file(LOG_FILE)

# Configure logging
logging.basicConfig(filename=LOG_FILE, level=logging.INFO, format='%(message)s')

# Create DSS Network
MasterFile = os.path.join("C:/Users/FORSH/Desktop/OpenDSS/Project/", 'new.dss')
dss.Text.Command(f'Redirect {MasterFile}')

# Simulation time parameters
stepsize = 1  # 1 second step size
duration = 10  # Run for 6 seconds
start_time = dt.datetime(2021, 1, 1)
times = [start_time + dt.timedelta(seconds=i) for i in range(duration)]

# Initial state
fault_added = False
fault_cleared = False
c = 1

# Function to add fault based on trigger
def add_fault(seconds):
    global fault_added
    global c
    if not fault_added:
        dss.Text.Command('New Capacitor.ReactiveControlCapacitor bus1=Bus5 phases=3 kvar=2750 kv=230')
        # transformers = dss.Transformers

        # # Set the first transformer as active
        # transformers.First()

        # # Iterate through all transformers
        # while True:
        #     transformer_name = transformers.Name()  # Get the name of the current transformer
        #     num_windings = transformers.NumWindings()  # Get the number of windings for the transformer
            
        #     logging.info(f"Transformer Name: {transformer_name}")
        #     logging.info(f"Number of Windings: {num_windings}")

        #     transformers.Wdg(2)  # Set the active winding
        #     tap = transformers.Tap(1.15)  # Get the tap setting for the active winding
        #     logging.info("-" * 40)  # Separator for better readability

        #     # Move to the next transformer, break if there are no more
        #     if not transformers.Next():
        #         break
        fault_added = True

for step, current_time in enumerate(times):

    # Solve OpenDSS network model
    dss.Solution.Solve()

    # Get the fractional hours and convert to seconds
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

    logging.info(f"Simulation Time: {hours} hours, {minutes} minutes, {seconds} seconds")
    logging.info("=" * 40)

    if fault_added and c:
        logging.info(f"Fault added successfully at time={seconds} secs.")
        c -= 1

    if fault_cleared:
        logging.info(f"Fault cleared and ready to add again.")

    trigger = True if (seconds == 2 - 1) else False
    if trigger and not fault_added:
        add_fault(seconds)

    if seconds == 4 - 1:
        dss.Text.Command(f'New Reactor.ReactiveLoad bus1=Bus2 bus2=Bus5 phases=1 kV=230 kvar=300000 conn=wye R=5 X=5000')
        # Access transformers
        # transformers = dss.Transformers

        # # Set the first transformer as active
        # transformers.First()

        # # Iterate through all transformers
        # while True:
        #     transformer_name = transformers.Name()  # Get the name of the current transformer
        #     num_windings = transformers.NumWindings()  # Get the number of windings for the transformer
            
        #     logging.info(f"Transformer Name: {transformer_name}")
        #     logging.info(f"Number of Windings: {num_windings}")

        #     transformers.Wdg(1)  # Set the active winding
        #     tap = transformers.Tap(1.15)  # Get the tap setting for the active winding
        #     logging.info("-" * 40)  # Separator for better readability

        #     # Move to the next transformer, break if there are no more
        #     if not transformers.Next():
        #         break

        fault_added = False
        fault_cleared = True

    # Total power consumed by the circuit
    total_power = dss.Circuit.TotalPower()
    loss = dss.Circuit.AllElementLosses()
    logging.info(f"DEBUG {loss}, {len(loss)}")
    logging.info(f"Total Power Consumed by Circuit: {int(total_power[0]):.3f} kW, {total_power[1]:.3f} kVar")
    l1=dss.Loads.Idx(3)
    logging.info(f"Idx Name: {dss.Loads.Name()}")
    logging.info("-" * 40)

    dss.Generators.First()
    # Iterate through all generators
    while True:
        generator_name = dss.Generators.Name()  # Get the name of the current generator
        power_factor = dss.Generators.PF()  # Get the power factor of the current generator
        kv = dss.Generators.kV()  # Voltage base for the active generator, kV
        kVARated = dss.Generators.kVARated()  # kVA rating of the generator
        kW = dss.Generators.kW()  # kW output for the active generator
        kvar = dss.Generators.kvar()  # kvar output for the active generator
        
        # Print all the generator details
        logging.info(f"Generator Name: {generator_name}")
        logging.info(f"Power Factor (PF): {power_factor}")
        logging.info(f"Voltage Base (kV): {kv}")
        logging.info(f"kVA Rating (kVARated): {kVARated}")
        logging.info(f"kW Output: {kW}")
        logging.info(f"kvar Output: {kvar}")

        if generator_name == "gen1":
            logging.info(f"Power Consumed: {int(loss[2]):.3f} kW, {loss[3]:.3f} kVar")
        if generator_name == "gen2":
            logging.info(f"Power Consumed: {int(loss[4]):.3f} kW, {loss[5]:.3f} kVar")
        if generator_name == "gen3":
            logging.info(f"Power Consumed: {int(loss[6]):.3f} kW, {loss[7]:.3f} kVar")

        logging.info("-" * 40)  # Separator for better readability
        
        # Move to the next generator, break if there are no more
        if not dss.Generators.Next() > 0:
            break

    # # Log Capacitor Details
    # logging.info("Capacitor Details:")
    # dss.Capacitors.First()

    # while True:
    #     capacitor_name = dss.Capacitors.Name()  # Get the name of the current capacitor

    #     kv = dss.Capacitors.kV()  # Bank kV rating
    #     kvar = dss.Capacitors.kvar()  # Total bank KVAR

    #     # Log capacitor details
    #     logging.info(f"Capacitor Name: {capacitor_name}")

    #     if capacitor_name == "c1":
    #         logging.info(f"Power Consumed: {int(loss[32]):.3f} kW, {loss[33]:.3f} kVar")

    #     logging.info(f"  kV Rating: {kv}")
    #     logging.info(f"  Total kvar: {kvar}")
    #     logging.info("-" * 40)  # Separator for better readability
        
    #     # Move to the next capacitor, break if there are no more
    #     if not dss.Capacitors.Next() > 0:
    #         break
    
    # Print Transformer Details
    logging.info("Transformer Details:")
    dss.Transformers.First()

    while True:
        transformer_name = dss.Transformers.Name()  # Get the name of the current transformer

        # Iterate through each winding of the transformer
        num_windings = dss.Transformers.NumWindings()  # Get the number of windings
        winding_details = []
        for i in range(num_windings):
            dss.Transformers.Wdg(i + 1)  # Set the active winding

            kv = dss.Transformers.kV()  # Voltage rating for the active winding
            kva = dss.Transformers.kVA()  # kVA rating for the active winding
            currents = dss.Transformers.strWdgCurrents()  # Winding currents

            # Store the winding details
            winding_details.append(f"Winding {i + 1}: kV={kv}, kVA={kva}, Currents={currents}")

        # Print transformer details
        logging.info(f"Transformer Name: {transformer_name}")

        if transformer_name == "t1":
            logging.info(f"(Power Consumed: {int(loss[20]):.3f} kW, {int(loss[21]):.3f} kVar)")
        if transformer_name == "t2":
            logging.info(f"(Power Consumed: {int(loss[22]):.3f} kW, {int(loss[23]):.3f} kVar)")
        if transformer_name == "t3":
            logging.info(f"(Power Consumed: {int(loss[24]):.3f} kW, {int(loss[25]):.3f} kVar)")

        for detail in winding_details:
            logging.info(detail)
        logging.info("-" * 40)  # Separator for better readability
        
        # Move to the next transformer, break if there are no more
        if not dss.Transformers.Next() > 0:
            break


    # Make sure the loads collection is initialized
    dss.Loads.First()

    # Iterate through all loads
    while True:
        load_name = dss.Loads.Name()  # Get the name of the current load
        kv = dss.Loads.kV()  # kV rating for the active load
        kVABase = dss.Loads.kVABase()  # Base load kVA
        kW = dss.Loads.kW()  # kW for the active load
        kvar = dss.Loads.kvar()  # Reactive power in kvar for active load
        pf = dss.Loads.PF()  # Power factor
        
        logging.info(f"No. of Loads: {dss.Loads.Count()}")
        # Print all the load details
        logging.info(f"Load Name: {load_name}")
        logging.info(f"Voltage Base (kV): {kv}")
        logging.info(f"Base Load (kVABase): {kVABase}")
        logging.info(f"kW: {kW}")
        logging.info(f"kvar: {kvar}")
        logging.info(f"Power Factor (PF): {pf}")

        if load_name == "load1":
            logging.info(f"Power Consumed: {int(loss[26]):.3f} kW, {loss[27]:.3f} kVar")
        if load_name == "load2":
            logging.info(f"Power Consumed: {int(loss[28]):.3f} kW, {loss[29]:.3f} kVar")
        if load_name == "load3":
            logging.info(f"Power Consumed: {int(loss[30]):.3f} kW, {loss[31]:.3f} kVar")
        if load_name == "injectionload":
            logging.info(f"Power Consumed: {int(loss[32]):.3f} kW, {loss[33]:.3f} kVar")
        logging.info("-" * 40)  # Separator for better readability
        
        # Move to the next load, break if there are no more
        if not dss.Loads.Next() > 0:
            break
        
    # Capture bus voltages
    logging.info("Bus Voltages:")
    bus_names = dss.Circuit.AllBusNames()
    for bus in bus_names:
        dss.Circuit.SetActiveBus(bus)
        voltages = dss.Bus.VMagAngle()  # Get magnitude and angle for each phase
        logging.info(f"  Bus: {bus}")
        for i in range(0, len(voltages), 2):
            logging.info(f"    V{i//2 + 1}: {voltages[i]/1000:.3f} kV, Angle: {voltages[i+1]:.2f}°")
    logging.info("-" * 40)

    # Get currents and sequence data for all lines
    logging.info("Line Currents and Sequence Voltages/Currents:")
    dss.Lines.First()
    while True:
        line_name = dss.Lines.Name()
        
        # Line currents
        currents = dss.CktElement.CurrentsMagAng()  # Get magnitude and angle of current for each phase
        bus1 = dss.Lines.Bus1().split('.')[0]
        bus2 = dss.Lines.Bus2().split('.')[0]
        power_consumed_message = ""
        if line_name == "line4_5":
            power_consumed_message = f"Power Consumed: {int(loss[8]):.3f} kW, {int(loss[9]):.3f} kVar)"
        elif line_name == "line4_6":
            power_consumed_message = f"Power Consumed: {int(loss[10]):.3f} kW, {int(loss[11]):.3f} kVar)"
        elif line_name == "line5_7":
            power_consumed_message = f"Power Consumed: {int(loss[12]):.3f} kW, {int(loss[13]):.3f} kVar)"
        elif line_name == "line6_9":
            power_consumed_message = f"Power Consumed: {int(loss[14]):.3f} kW, {int(loss[15]):.3f} kVar)"
        elif line_name == "line7_8":
            power_consumed_message = f"Power Consumed: {int(loss[16]):.3f} kW, {int(loss[17]):.3f} kVar)"
        elif line_name == "line8_9":
            power_consumed_message = f"Power Consumed: {int(loss[18]):.3f} kW, {int(loss[19]):.3f} kVar)"
        
        # Construct the line message
        line_message = f"  Line: {line_name} ({power_consumed_message}"
        
        # Print the first 3 magnitudes and angles (I1, I2, and I3) only
        for i in range(0, 12, 2):  # Loop through only the first 6 elements
            line_message += f"    I{i//2 + 1}: {currents[i]:.3f} A, Angle: {currents[i+1]:.2f}°"
        
        seq_voltages = dss.CktElement.CplxSeqVoltages()

        # Extract the first 6 quantities (real and imaginary parts for the first 3 sequence components)
        v0_real, v0_img = seq_voltages[0], seq_voltages[1]
        v1_real, v1_img = seq_voltages[2], seq_voltages[3]
        v2_real, v2_img = seq_voltages[4], seq_voltages[5]

        # Append complex sequence voltages to the line message
        line_message += "\n    Complex Sequence Voltages:"
        line_message += f"\n      V0 (Gnd): {v0_real/1000:.3f} + j{v0_img/1000:.3f} kV"
        line_message += f"\n      V1 (+ve): {v1_real/1000:.3f} + j{v1_img/1000:.3f} kV"
        line_message += f"\n      V2 (-ve): {v2_real/1000:.3f} + j{v2_img/1000:.3f} kV"
        
        logging.info(line_message)
        
        if not dss.Lines.Next() > 0:
            break

    # Frequency
    frequency = dss.Vsources.Frequency()
    logging.info(f"\nFrequency (Hz): {frequency}")
    logging.info("=" * 40)
