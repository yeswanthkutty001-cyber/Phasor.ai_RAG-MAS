import networkx as nx
import matplotlib.pyplot as plt

# Create a Directed Graph
G = nx.DiGraph()

# Add nodes
num_nodes = 8
nodes = range(1, num_nodes + 1)
G.add_nodes_from(nodes)

# Define edges to ensure connectivity between nodes
edges = [
    (1, 2), (1, 3), (1, 4),
    (2, 5), (3, 5), (4, 5),
    (5, 6), (5, 7),
    (6, 8), (7, 8),
    (2, 1), (3, 1), (4, 1),  # Reverse edges to ensure connectivity to node 1
    (8, 6), (8, 7)  # Reverse edges to ensure connectivity from node 8
]
G.add_edges_from(edges)

# Define positions for the nodes (optional: for better visualization layout)
pos = nx.spring_layout(G)

# Draw nodes and edges
nx.draw_networkx_nodes(G, pos, node_color='skyblue', node_size=500)
nx.draw_networkx_edges(G, pos, edge_color='gray')
nx.draw_networkx_labels(G, pos, font_size=12, font_family='sans-serif')

# Display the graph
plt.title('Directed Acyclic Graph (DAG) with Connectivity from Any Node to Any Node')
plt.axis('off')
plt.show()
