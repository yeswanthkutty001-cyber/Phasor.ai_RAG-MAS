# load_shedding_app.py (or any filename you prefer)

import streamlit as st
from pyvis.network import Network
from itertools import combinations
import time
import numpy as np

# Define the Node class
class Node:
    def __init__(self, real_power, priority):
        self.real_power = real_power
        self.priority = priority
        self.selected = False

# Function to generate all combinations of nodes and check if they meet the target power
def generate_combinations(nodes, target_real, tolerance):
    best_combination = None
    best_power = None
    for r in range(1, len(nodes) + 1):
        for comb in combinations(nodes, r):
            total_power = sum(node.real_power for node in comb)
            if target_real - tolerance <= total_power <= target_real + tolerance:
                if best_power is None or abs(total_power - target_real) < abs(best_power - target_real):
                    best_combination = comb
                    best_power = total_power
    return best_combination, best_power

# Main function to find the combination of nodes that meet the target real power
def find_combination(nodes_by_priority, target_real, tolerance):
    selected_nodes = set()
    found_valid_combination = False
    for r in range(5, 0, -1):
        nodes_to_check = []
        for priority in range(5, 6 - r, -1):
            nodes_to_check.extend(nodes_by_priority[priority])
        best_combination, best_power = generate_combinations(nodes_to_check, target_real, tolerance)
        if best_combination:
            selected_nodes.update(best_combination)
            found_valid_combination = True
            break
    return selected_nodes, best_power, found_valid_combination

def run_load_shedding_app():
    with st.container(border=True):
        st.subheader("Load Shedding Suggestions 🔋 *[:blue[Conceptual Feature]]*",divider="orange")
        st.info(" This is a conceptual feature designed to illustrate the underlying logic and its functionality. It does not retrieve any data from the database.", icon="ℹ️")
        # st.info("The primary reason for not implementing this feature is the absence of surplus load conditions.", icon="ℹ️")
        st.subheader("Find the optimal combination of loads to shed")

        nodes_by_priority = {
            1: [Node(10, 1), Node(20, 1), Node(30, 1)],
            2: [Node(15, 2), Node(25, 2), Node(35, 2)],
            3: [Node(40, 3), Node(50, 3)],
            4: [Node(60, 4), Node(70, 4), Node(80, 4)],
            5: [Node(90, 5), Node(100, 5), Node(110, 5)]
        }

        gr = st.container(border=True)
        c1, c2 = gr.columns([1, 3])

        with c1:
            measure = "**Real Power (kW)**"
            qun = "Kw"
            go = st.container(border=True)
            measure = go.radio("Power Type", ["**Real Power (kW)**", "**Reactive Power (KVAR)**"], index=None)
            if measure == "**Real Power (kW)**":
                qun = "kw"
            elif measure == "**Reactive Power (KVAR)**":
                qun = "kvar"

        with c2:
            first = st.container(border=True)
        col1, col2 = first.columns(2)
        with col1:
            if not measure:
                measure = "**Real Power (kW)**"
            target_real = st.number_input(f"Target {measure}", min_value=0, value=200, step=10)
        with col2:
            tolerance = st.number_input("Tolerance", min_value=0, value=20, step=10)

        def plot_network(nodes_by_priority, selected_nodes=None):
            if selected_nodes is None:
                selected_nodes = set()
            net = Network(height="600px", width="100%", bgcolor="#ffffff", font_color="black", notebook=True)
            node_id = 0
            node_map = {}
            for priority in range(1, 6):
                for node in nodes_by_priority[priority]:
                    node_map[node] = node_id
                    node_color = 'red' if node in selected_nodes else '#87CEEB'
                    net.add_node(node_id, label=f'Node {node_id+1}\nRating: {node.real_power} {qun}\nPriority: {node.priority}',
                                title=f'Real Power: {node.real_power} kW\nPriority: {node.priority}', color=node_color)
                    node_id += 1
            for priority in range(1, 5):
                for node in nodes_by_priority[priority]:
                    for child in nodes_by_priority[priority + 1]:
                        net.add_edge(node_map[node], node_map[child], color='#DCDCDC')
            net.set_options(""" 
            var options = {
            "physics": {
                "enabled": false
            },
            "nodes": {
                "shape": "dot",
                "size": 20,
                "font": {
                "size": 14
                }
            }
            }
            """)
            return net

        net = plot_network(nodes_by_priority)

        with st.expander(label="Default Layout", expanded=False):
            st.header("Default Network Graph:")
            st.components.v1.html(net.generate_html(), height=600)

        if st.button("Run Load Shedding 🚀"):
            with st.spinner(text="Computing...."):
                time.sleep(5)

            selected_nodes, selected_power, found_valid_combination = find_combination(nodes_by_priority, target_real, tolerance)

            net = plot_network(nodes_by_priority, selected_nodes)
            with st.container(border=True):
                st.header("Updated Network Graph:")
                st.components.v1.html(net.generate_html(), height=600)

                if selected_nodes:
                    st.success(f"Selected nodes with total {measure}: {selected_power:.2f} {qun}", icon="💡")
                    for node in selected_nodes:
                        st.info(f"Node Rating: {node.real_power} {qun} - Priority Level: {node.priority}", icon="⚠")
                else:
                    st.warning("No valid combination found within the tolerance. 🤔")
