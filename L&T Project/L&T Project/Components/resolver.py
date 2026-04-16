import json
import asyncio
import websockets
from datetime import datetime
import streamlit as st
import threading
import queue

# Global variables for state management
sent_messages = []
current_master_type = "Under-Voltage"
current_node_type = "SLG"
current_line_object = "Line4_5"
current_source = "RPA-1"
message_queue = queue.Queue()
triggerFaultResolve = False
triggerGridResolve = False

# Function to initialize WebSocket client
async def init_websocket():
    uri = "ws://localhost:8766"
    ws_client = await websockets.connect(uri)
    return ws_client

# Function to update global state
def update_global_state(state_type, value):
    global current_master_type, current_node_type, current_line_object, current_source
    if state_type == 'master':
        current_master_type = value
    elif state_type == 'node':
        current_node_type = value
    elif state_type == 'line':
        current_line_object = value
    elif state_type == 'source':
        current_source = value
    
    # Debug log for state update
    print(f"Updating global state: {state_type} -> {value}")
    
    # Always push a full state update to the queue
    message_queue.put({
        'selected_master_type': current_master_type,
        'selected_node_type': current_node_type,
        'selected_line_object': current_line_object,
        'selected_source': current_source
    })

# Function to be called when the "Send MasterAgent" button is pressed
def on_master_send_button_click(grid_fault_type):
    global triggerGridResolve, sent_messages, current_master_type
    triggerGridResolve = True
    print("Grid Resolve Trigger set to", triggerGridResolve)

    message = {
        "requestType": "StabilizeGrid",
        "unstable_type": grid_fault_type,
        "Source": "S-ZMA",
        "BusID": "Bus1",
        "BusData": {"Voltage": "220V"},
        "timestamp": datetime.now().strftime('%Y-%m-%d %H:%M:%S.%f')[:-3]
    }
    sent_messages.append(message)
    update_global_state('master', grid_fault_type)

# Function to be called when the "Send NodeAgent" button is pressed
def on_node_send_button_click(node_fault_type, line_object, source):
    global triggerFaultResolve, sent_messages
    triggerFaultResolve = True
    print("Fault Resolve Trigger set to", triggerFaultResolve)

    message = {
        "requestType": "ResolveFault",
        "FaultType": node_fault_type,
        "FaultObject": line_object,
        "TripRelay": True,
        "Source": source,
        "BusID": "Bus2",
        "BusData": {"Current": "15A"},
        "timestamp": datetime.now().strftime('%Y-%m-%d %H:%M:%S.%f')[:-3]
    }
    sent_messages.append(message)
    update_global_state('node', node_fault_type)
    update_global_state('line', line_object)
    update_global_state('source', source)

async def faultResolve(websocket, fault_type, fault_object, trip_relay, source):
    timestamp = datetime.now().strftime('%Y-%m-%d %H:%M:%S.%f')[:-3]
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
    timestamp = datetime.now().strftime('%Y-%m-%d %H:%M:%S.%f')[:-3]
    grid_info = {
        "requestType": "StabilizeGrid",
        "timestamp": timestamp,
        "balanceGrid": balanceGrid,
        "unstabilityCause": unstable_type,
        "source": source
    }
    await websocket.send(json.dumps(grid_info))
    print("\nDEBUG: Sent grid resolve info:", json.dumps(grid_info))

async def data_server(websocket):
    global triggerFaultResolve, triggerGridResolve
    thread_safe_state = {}
    
    async for message in websocket:
        try:
            # Update thread-safe state if new data is available
            while not message_queue.empty():
                thread_safe_state = message_queue.get_nowait()
                print(f"DEBUG: Current thread_safe_state: {thread_safe_state}")
            
            data = json.loads(message)
            request_type = data.get("requestType")

            if request_type == "Value":
                bus_id = data.get("BusID")
                bus_data = data.get("BusData")
                source = data.get("Source")
                timestamp = data.get("timestamp")

                if source == "MasterAgent" and triggerGridResolve:
                    master_type = thread_safe_state.get('selected_master_type', current_master_type)  # Use thread-safe state or fallback to current_master_type
                    print(f"[MasterAgent] Processing Grid Resolve:\nBusID: {bus_id}\nData: {bus_data}")
                    await gridResolve(websocket, master_type, True, "S-ZMA")
                    triggerGridResolve = False


                elif source.startswith("NodeAgent") and triggerFaultResolve:
                    node_type = thread_safe_state.get('selected_node_type', current_node_type)
                    line_object = thread_safe_state.get('selected_line_object', current_line_object)
                    source = thread_safe_state.get('selected_source', current_source)
                    print(f"[NodeAgent] Processing Fault Resolve:\nBusID: {bus_id}\nData: {bus_data}")
                    await faultResolve(websocket, node_type, line_object, True, source)
                    triggerFaultResolve = False

                else:
                    print(f"[Unhandled] Value Message:\nBusID: {bus_id}\nData: {bus_data}")

        except json.JSONDecodeError as e:
            print(f"ERROR: Failed to decode JSON message: {e}")
        except KeyError as e:
            print(f"ERROR: Missing key in thread_safe_state: {e}")
        except Exception as e:
            print(f"ERROR: An unexpected error occurred: {e}")

async def main():
    start_server = websockets.serve(data_server, 'localhost', 8766)
    await start_server
    await asyncio.Future()

def setup_ui():
    st.subheader("Fault and Grid Condition Resolver 🛠️",divider='orange')

    col_node, col_grid, col_sent = st.columns([1, 1, 2])

    with col_grid:
        with st.container(border=True):
            st.subheader("Grid Resolver:",divider='orange')
            agent_type = st.selectbox("Select Source:",['S-ZMA'])
            grid_fault_type = st.selectbox(
                "Select Grid Fault Type:",
                ["Under-Voltage", "Over-Voltage", "Under-Frequency", "Over-Frequency", "Reactive-Over-Load", "Under-Load", "Over-Load"]
            )
            if st.button("Send Grid Fault Resolver"):
                on_master_send_button_click(grid_fault_type)

    with col_node:
        with st.container(border=True):
            st.subheader("Node Resolver:",divider='orange')
            source = st.selectbox("Select Source:", [f"RPA-{i}" for i in range(1, 10)])
            node_fault_type = st.selectbox("Select Node Fault Type:", ["SLG", "DLG", "TLG", "LL", "LLL", "OC"])
            line_object = st.selectbox("Select Line Object:", ["Line4_5", "Line4_6", "Line5_7", "Line6_9", "Line7_8", "Line8_9"])
            if st.button("Send Node Fault Resolver"):
                on_node_send_button_click(node_fault_type, line_object, source)

    with col_sent:
        with st.container(border=True):
            st.subheader("Sent Messages:",divider='orange')
            if sent_messages:
                latest_message = sent_messages[-1]
                formatted_msg = json.dumps(latest_message, indent=4)
                st.code(formatted_msg, language="json")
            else:
                st.info("No messages sent yet.")

def run_resolver():
    ws_thread = threading.Thread(target=lambda: asyncio.run(main()))
    ws_thread.daemon = True
    ws_thread.start()
    setup_ui()
