package demo;

import com.mxgraph.layout.mxFastOrganicLayout;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.util.mxConstants;
import com.mxgraph.view.mxGraph;

import jade.core.AID;
import jade.core.Agent;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.wrapper.ContainerController;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.triangulate.DelaunayTriangulationBuilder;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.MultiLineString;
import org.locationtech.jts.geom.LineString;

import javax.swing.*;
import java.awt.Color;
import java.util.*;

public class MasterAgent extends Agent {

    private Map<String, Coordinate> nodeCoordinates = new HashMap<>();
    private Map<String, List<Coordinate>> subAgentCoordinates = new HashMap<>();
    private List<Edge> finalEdges = new ArrayList<>();
    private mxGraph graph;
    private Object parent;
    private Map<String, Boolean> nodeStatus = new HashMap<>();
    private mxGraphComponent graphComponent;
    private Map<String, Object> vertexObjects = new HashMap<>();
    private Map<String, Object> containerObjects = new HashMap<>();
    private int num_agents = 2;

    protected void setup() {
        System.out.println("Master Agent " + getAID().getName() + " is ready.");

        // Create 2 NodeAgents
        int num_agents = 2;
        try {
            for (int i = 1; i <= num_agents; i++) {
                String agentName = "NodeAgent" + i;
                String agentClass = "demo.NodeAgent";
                int busId = i; // Assign a unique bus ID to each NodeAgent
                Object[] args = { busId }; // Pass busId as an argument

                // Create the container
                Profile profile = new ProfileImpl();
                profile.setParameter(Profile.CONTAINER_NAME, "zone" + i);

                // Create the agent and start it in the specified container
                ContainerController container = jade.core.Runtime.instance().createAgentContainer(profile);
                container.createNewAgent(agentName, agentClass, args).start();

                nodeStatus.put(agentName, false); // Initialize status as false (red)
            }

            // Add MasterAgent as a node
            nodeCoordinates.put(getAID().getLocalName(), new Coordinate(5.0, 5.0)); // Example coordinates for
                                                                                    // MasterAgent
        } catch (Exception e) {
            e.printStackTrace();
        }

        // Add behavior to receive messages from NodeAgents
        addBehaviour(new ReceiveCoordinatesBehaviour());

        // Initialize graph visualization
        graph = new mxGraph();
        parent = graph.getDefaultParent();
        graphComponent = new mxGraphComponent(graph); // Initialize the class-level variable
        JFrame frame = getContentPane();
        frame.getContentPane().add(graphComponent);
        
     // Schedule randomlyChooseSenderNode to be called after 5 seconds
        addBehaviour(new jade.core.behaviours.WakerBehaviour(this, 5000) {
            protected void onWake() {
                randomlyChooseSenderNode();
                System.out.println("MASTER AGENT: " + nodeStatus);
//                checkNodeColor("NodeAgent1");
            }
        });
    }

    private void updateNodeStatus(String nodeName, boolean status) {
        nodeStatus.put(nodeName, status);
        SwingUtilities.invokeLater(() -> {
            if (status) {
                changeNodeColor(nodeName, "#00FF00"); // Change color to green
            } else {
                changeNodeColor(nodeName, "#FF0000"); // Change color to red
            }
        });
    }


    private void refreshGraph() {
        graph.refresh();
        graph.repaint();
    }
    
    private void checkNodeColor(String nodeName) {
        Object[] cells = graph.getChildVertices(parent);
        for (Object cell : cells) {
            String cellValue = graph.getModel().getValue(cell).toString();
            if (cellValue.equals(nodeName)) {
                String color = (String)graph.getCellStyle(cell).get(mxConstants.STYLE_FILLCOLOR);
                System.out.println("Current color of " + nodeName + ": " + color);
                break;
            }
        }
    }


    private void changeNodeColor(String nodeName, String colorHex) {
        graph.getModel().beginUpdate();
        try {
            Object[] cells = graph.getChildVertices(parent);
            for (Object cell : cells) {
                String cellValue = graph.getModel().getValue(cell).toString();
                if (cellValue.equals(nodeName)) {
                    graph.setCellStyles(mxConstants.STYLE_FILLCOLOR, colorHex, new Object[] { cell });
                    System.out.println("Changed color of " + nodeName + " to " + colorHex);
                    checkNodeColor(nodeName);  // Verify the color change
                    break;
                }
            }
        } finally {
            graph.getModel().endUpdate();
            refreshGraph();  // Refresh the graph
        }
    }



    private void visualizeGraph() {
        // Ensure that graph updates are synchronized
        SwingUtilities.invokeLater(() -> {
            graph.getModel().beginUpdate();
            try {
                // Clear existing graph
                graph.removeCells(graph.getChildVertices(graph.getDefaultParent()));

                // Configure styles for nodes and edges
                Map<String, Object> nodeStyle = new HashMap<>();
                nodeStyle.put(mxConstants.STYLE_SHAPE, mxConstants.SHAPE_RECTANGLE);
                nodeStyle.put(mxConstants.STYLE_ROUNDED, true);
                nodeStyle.put(mxConstants.STYLE_FILLCOLOR, "#ffffff");
                nodeStyle.put(mxConstants.STYLE_STROKECOLOR, "#000000");
                nodeStyle.put(mxConstants.STYLE_FONTCOLOR, "#000000");
                nodeStyle.put(mxConstants.STYLE_FONTSTYLE, mxConstants.FONT_BOLD);
                nodeStyle.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_TOP); // Align text to the top
                nodeStyle.put(mxConstants.STYLE_ALIGN, mxConstants.ALIGN_CENTER); // Center text horizontally
                graph.getStylesheet().putCellStyle("nodeStyle", nodeStyle);

                // Style for container box
                // Style for container box
                Map<String, Object> containerStyle = new HashMap<>();
                containerStyle.put(mxConstants.STYLE_SHAPE, mxConstants.SHAPE_RECTANGLE); // Shape is rectangle
                containerStyle.put(mxConstants.STYLE_FILLCOLOR, "#d3d3d3"); // Light gray fill color
                containerStyle.put(mxConstants.STYLE_STROKECOLOR, "#000000");
                containerStyle.put(mxConstants.STYLE_OPACITY, 80); // Adjust opacity if needed
                containerStyle.put(mxConstants.STYLE_MOVABLE, false); // Ensure container box is not movable
                containerStyle.put(mxConstants.STYLE_RESIZABLE, false); // Ensure container box is not resizable
                containerStyle.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_TOP); // Align vertically to the
                                                                                             // top
                containerStyle.put(mxConstants.STYLE_ALIGN, mxConstants.ALIGN_LEFT); // Align horizontally to left
                containerStyle.put(mxConstants.STYLE_ROUNDED, true); // Round the corners of the container
                containerStyle.put(mxConstants.STYLE_ARCSIZE, 10); // Adjust corner roundness as needed
                containerStyle.put(mxConstants.STYLE_SHADOW, true); // Add shadow for visual effect
                containerStyle.put(mxConstants.STYLE_GLASS, true); // Make it look like glass
                containerStyle.put(mxConstants.STYLE_SPACING_LEFT, 0); // Remove left padding
                containerStyle.put(mxConstants.STYLE_SPACING_RIGHT, 0); // Remove right padding
                containerStyle.put(mxConstants.STYLE_SPACING_TOP, 0); // Remove top padding
                containerStyle.put(mxConstants.STYLE_SPACING_BOTTOM, 0); // Remove bottom padding
                containerStyle.put(mxConstants.STYLE_LABEL_POSITION, mxConstants.ALIGN_CENTER); // Center the label
                                                                                                // horizontally
                graph.getStylesheet().putCellStyle("containerStyle", containerStyle);

                // Fixed factor for positioning
                double xfactor = 4.0;
                double yfactor = 5.0;

                // Draw NodeAgents and connect edges
                for (Map.Entry<String, Coordinate> entry : nodeCoordinates.entrySet()) {
                    String nodeAgentName = entry.getKey();
                    Coordinate nodeCoord = entry.getValue();

                    // Calculate static positions based on coordinates multiplied by factor
                    double nodeX = nodeCoord.x * xfactor; // Adjust this value for desired x-axis factor
                    double nodeY = nodeCoord.y * yfactor; // Adjust this value for desired y-axis factor

                    double nodeWidth = 30 * xfactor;
                    double nodeHeight = 17 * yfactor;

                    // Insert NodeAgent vertex
                    Object nodeVertex = graph.insertVertex(parent, null, nodeAgentName, nodeX, nodeY, nodeWidth,
                            nodeHeight, "nodeStyle");
                    vertexObjects.put(nodeAgentName, nodeVertex);

                    // Calculate container box position centered on NodeAgent
                    double containerWidth = nodeWidth + 100; // Width of the container box
                    double containerHeight = nodeHeight + 10; // Height of the container box
                    double containerX = 0; // Center horizontally
                    double containerY = 17; // Adjust vertically as needed

                    // Insert container box as child vertex of NodeAgent
                    Object containerVertex = graph.insertVertex(nodeVertex, null, "", containerX, containerY,
                            containerWidth, containerHeight, "containerStyle");
                    containerObjects.put(nodeAgentName + "_container", containerVertex);

                    // Draw sub-agents near the NodeAgent with offset
                    List<Coordinate> subAgentCoords = generateSubAgentCoordinates(nodeCoord); // Function to generate
                                                                                              // sub-agent coordinates
                    for (int i = 0; i < subAgentCoords.size(); i++) {
                        Coordinate subCoord = subAgentCoords.get(i);
                        double subX = subCoord.x * xfactor;
                        double subY = subCoord.y * yfactor;
                        String subAgentName = "SubAgent" + nodeAgentName + "_" + i;
                        Object subVertex = graph.insertVertex(parent, null, subAgentName, subX, subY, 40, 40,
                                mxConstants.SHAPE_ELLIPSE);
                        vertexObjects.put(subAgentName, subVertex);

                        // Draw edge from NodeAgent to SubAgent
                        graph.insertEdge(parent, null, "", nodeVertex, subVertex);
                    }
                }

                // Draw edges based on finalEdges
                int num_agents = 2;
                for (Edge edge : finalEdges) {
                    String fromNode = "NodeAgent" + edge.from;
                    String toNode = "NodeAgent" + edge.to;
                    graph.insertEdge(parent, null, "", vertexObjects.get(fromNode), vertexObjects.get(toNode));

                    // Connect MasterAgent to NodeAgent
                    if (edge.from == num_agents) { // Assuming '2' is the index of MasterAgent in nodeCoordinates
                        graph.insertEdge(parent, null, "", vertexObjects.get("MasterAgent"), vertexObjects.get(toNode));
                    }

                    // Connect NodeAgent to MasterAgent
                    if (edge.to == num_agents) { // Assuming '2' is the index of MasterAgent in nodeCoordinates
                        graph.insertEdge(parent, null, "", vertexObjects.get(fromNode),
                                vertexObjects.get("MasterAgent"));
                    }
                }

            } finally {
                graph.getModel().endUpdate();
                mxFastOrganicLayout layout = new mxFastOrganicLayout(graph);
                layout.execute(parent);
            }
        });
    }

    private List<Coordinate> generateSubAgentCoordinates(Coordinate nodeCoord) {
        List<Coordinate> subAgentCoords = new ArrayList<>();
        // Generate sub-agent coordinates relative to the nodeCoord
        // Example: Adding offsets to avoid overlapping, you can adjust as per your
        // layout logic
        subAgentCoords.add(new Coordinate(nodeCoord.x + 1, nodeCoord.y + 1));
        subAgentCoords.add(new Coordinate(nodeCoord.x - 1, nodeCoord.y - 1));
        return subAgentCoords;
    }

    private class ReceiveCoordinatesBehaviour extends CyclicBehaviour {
        public void action() {
            ACLMessage msg = receive();
            if (msg != null) {
                String senderName = msg.getSender().getLocalName();

                if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("COORD")) {
                    // Extract and process both node agent and subagent coordinates
                    String[] parts = msg.getContent().split(";");

                    for (String part : parts) {
                        if (part.startsWith("COORD")) {
                            // Handle coordinate message from NodeAgent
                            String[] content = part.substring("COORD".length()).split(",");
                            double x = Double.parseDouble(content[1]);
                            double y = Double.parseDouble(content[2]);
                            nodeCoordinates.put(senderName, new Coordinate(x, y));
                            System.out.println(
                                    "MasterAgent received coordinates from " + senderName + ": (" + x + ", " + y + ")");
                        } else if (part.startsWith("SUBCOORD")) {
                            // Handle coordinate message from SubAgent
                            String[] content = part.substring("SUBCOORD".length()).split(",");
                            String subAgentName = content[0];
                            double x = Double.parseDouble(content[1]);
                            double y = Double.parseDouble(content[2]);
                            // Assuming the subAgentName format is "SubAgentNodeAgentX_0" or
                            // "SubAgentNodeAgentX_1"
                            String nodeAgentName = subAgentName.substring("SubAgent".length(),
                                    subAgentName.lastIndexOf("_"));
                            System.out.println("MasterAgent received coordinates from " + subAgentName + ": (" + x
                                    + ", " + y + ")");
                            subAgentCoordinates.computeIfAbsent(nodeAgentName, k -> new ArrayList<>())
                                    .add(new Coordinate(x, y));
                        }
                    }

                    // Check if we have received coordinates from all nodes
                    int num_agents = 2; // Assuming there are 2 NodeAgents
                    if (nodeCoordinates.size() == num_agents + 1) {
                        // Perform actions when all coordinates are received
                        processCoordinates();
                    }

                    // Update the visualization immediately
                    visualizeGraph();

                } else if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("DATA:")) {
                    // Handle data messages
                    String[] dataParts = msg.getContent().substring(5).split(",");

                    if (dataParts.length >= 6) { // Ensure all required data parts are present
                        String busId = dataParts[0].split(":")[1].trim();
                        String datetime = dataParts[1].substring(dataParts[1].indexOf(":") + 1).trim(); // Include both
                                                                                                        // date and time
                        String voltage = dataParts[2].split(":")[1].trim();
                        String current = dataParts[3].split(":")[1].trim();
                        String power = dataParts[4].split(":")[1].trim();
                        String frequency = dataParts[5].split(":")[1].trim();

                        datetime = datetime.replace("T", " ");

                        // Mapping busId to nodeAgentId
                        int busIndex = Integer.parseInt(busId.replace("bus", "")) - 1;
                        String nodeAgentId = "NodeAgent" + busIndex;

                        // Update the data within the container of the corresponding nodeAgent
                        Object containerVertex = containerObjects.get(nodeAgentId + "_container");
                        if (containerVertex != null) {
                            String dataText = String.format("%s\n%s\n%s\n%s\n%s\n%s",
                                    "Bus ID: " + busId,
                                    "Datetime: " + datetime,
                                    "Voltage: " + voltage,
                                    "Current: " + current,
                                    "Power: " + power,
                                    "Frequency: " + frequency);
                            graph.getModel().setValue(containerVertex, dataText);
                        }
                    }
                } else if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("ACK:")) {
                    // Handle acknowledgment messages
                    System.out.println("Received acknowledgment from " + senderName);
                    updateNodeStatus(senderName, true); // Update node status to green
                }
            } else {
                block();
            }
        }
    }

    private void processCoordinates() {
        // Construct directed graph
        List<Edge> delaunayEdges = delaunayTriangulation(new ArrayList<>(nodeCoordinates.values()));
        List<Edge> gabrielEdges = gabrielGraph(new ArrayList<>(nodeCoordinates.values()), delaunayEdges);
        List<Edge> directedEdges = assignDirections(new ArrayList<>(nodeCoordinates.values()), gabrielEdges);
        finalEdges = ensureFullConnectivity(new ArrayList<>(nodeCoordinates.values()), directedEdges);

        // Print final edges of the directed graph
        System.out.println("\nFinal Edges of the Directed Graph:");
        finalEdges.forEach(System.out::println);

        // Send neighbors to each NodeAgent
        sendNeighbors();

        // Visualize the graph
        visualizeGraph();

     // Randomly select a NodeAgent
        List<String> nodeNames = new ArrayList<>(nodeCoordinates.keySet());
        Random rand = new Random();
        String randomNode;
        do {
            randomNode = nodeNames.get(rand.nextInt(nodeNames.size()));
        } while (randomNode.equals(getAID().getLocalName())); // Ensure selected node is not MasterAgent

        // Send a message to the selected NodeAgent
        ACLMessage cmd = new ACLMessage(ACLMessage.PROPAGATE);
        cmd.addReceiver(new AID(randomNode, AID.ISLOCALNAME));
        cmd.setContent("BROADCAST: Hello from MasterAgent");
        send(cmd);

        System.out.println("MasterAgent sent message to " + randomNode);

    }

    private void sendNeighbors() {
        StringBuilder edgeDetails = new StringBuilder();
        for (Edge edge : finalEdges) {
            edgeDetails.append("EDGE:").append(edge.from + 1).append("->").append(edge.to + 1).append(";");
        }

        if (edgeDetails.length() > 0) {
            edgeDetails.setLength(edgeDetails.length() - 1);
        }

        for (String nodeName : nodeCoordinates.keySet()) {
            ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
            msg.addReceiver(new AID(nodeName, AID.ISLOCALNAME));
            msg.setContent("GRAPH:" + edgeDetails.toString());
            send(msg);
        }
    }
    
 // Add this method to randomly choose a sender node
    private void randomlyChooseSenderNode() {
        Random random = new Random(); // Number of NodeAgents
        int randomSenderId = random.nextInt(num_agents) + 1;
        AID senderAID = new AID("NodeAgent" + randomSenderId, AID.ISLOCALNAME);

        ACLMessage msg = new ACLMessage(ACLMessage.REQUEST);
        msg.addReceiver(senderAID);
        msg.setContent("UNICAST");
        send(msg);
        System.out.println("MASTER AGENT: Sending Unicast to NodeAgent" + randomSenderId);
    }

    private List<String> findNeighbors(String nodeName) {
        List<String> neighbors = new ArrayList<>();
        for (Edge edge : finalEdges) {
            if (("NodeAgent" + edge.from).equals(nodeName)) {
                neighbors.add("NodeAgent" + edge.to);
            }
        }
        return neighbors;
    }

    private static List<Edge> delaunayTriangulation(List<Coordinate> nodes) {
        GeometryFactory geometryFactory = new GeometryFactory();
        DelaunayTriangulationBuilder builder = new DelaunayTriangulationBuilder();

        // Create Geometry object from Coordinate array
        Geometry points = geometryFactory.createMultiPointFromCoords(nodes.toArray(new Coordinate[0]));

        builder.setSites(points); // Now setSites expects a Geometry object

        // Perform triangulation and get edges
        MultiLineString triangulation = (MultiLineString) builder.getEdges(geometryFactory);

        List<Edge> edges = new ArrayList<>();
        for (int i = 0; i < triangulation.getNumGeometries(); i++) {
            LineString lineString = (LineString) triangulation.getGeometryN(i);
            Coordinate[] coords = lineString.getCoordinates();
            int from = findNodeIndex(nodes, coords[0]);
            int to = findNodeIndex(nodes, coords[1]);
            edges.add(new Edge(from, to));
        }

        return edges;
    }

    private static int findNodeIndex(List<Coordinate> nodes, Coordinate coord) {
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).equals(coord)) {
                return i;
            }
        }
        return -1;
    }

    public static List<Edge> gabrielGraph(List<Coordinate> nodes, List<Edge> edges) {
        List<Edge> gabrielEdges = new ArrayList<>();
        for (Edge edge : edges) {
            Coordinate u = nodes.get(edge.from);
            Coordinate v = nodes.get(edge.to);
            Coordinate midPoint = new Coordinate((u.x + v.x) / 2, (u.y + v.y) / 2);
            double radius = distance(u, midPoint);

            boolean isGabriel = true;
            for (Coordinate node : nodes) {
                if (!node.equals(u) && !node.equals(v) && distance(node, midPoint) < radius) {
                    isGabriel = false;
                    break;
                }
            }
            if (isGabriel) {
                gabrielEdges.add(edge);
            }
        }
        return gabrielEdges;
    }

    public static List<Edge> assignDirections(List<Coordinate> nodes, List<Edge> edges) {
        List<Edge> directedEdges = new ArrayList<>();
        for (Edge edge : edges) {
            Coordinate u = nodes.get(edge.from);
            Coordinate v = nodes.get(edge.to);
            if (u.x + u.y < v.x + v.y) {
                directedEdges.add(new Edge(nodes.indexOf(u), nodes.indexOf(v)));
            } else {
                directedEdges.add(new Edge(nodes.indexOf(v), nodes.indexOf(u)));
            }
        }
        return directedEdges;
    }

    public static List<Edge> ensureFullConnectivity(List<Coordinate> nodes, List<Edge> edges) {
        List<Edge> finalEdges = new ArrayList<>(edges);
        Map<Integer, List<Integer>> adjList = new HashMap<>();
        for (Edge edge : edges) {
            adjList.computeIfAbsent(edge.from, k -> new ArrayList<>()).add(edge.to);
        }

        for (int i = 0; i < nodes.size(); i++) {
            for (int j = 0; j < nodes.size(); j++) {
                if (i != j && !hasPath(adjList, i, j)) {
                    finalEdges.add(new Edge(i, j));
                    adjList.computeIfAbsent(i, k -> new ArrayList<>()).add(j);
                }
            }
        }

        return finalEdges;
    }

    public static boolean hasPath(Map<Integer, List<Integer>> adjList, int start, int end) {
        Set<Integer> visited = new HashSet<>();
        Queue<Integer> queue = new LinkedList<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            int current = queue.poll();
            if (current == end) {
                return true;
            }
            if (!visited.contains(current)) {
                visited.add(current);
                List<Integer> neighbors = adjList.get(current);
                if (neighbors != null) {
                    queue.addAll(neighbors);
                }
            }
        }
        return false;
    }

    public static double distance(Coordinate a, Coordinate b) {
        return Math.sqrt(Math.pow(a.x - b.x, 2) + Math.pow(a.y - b.y, 2));
    }

    private JFrame getContentPane() {
        JFrame frame = new JFrame("Directed Graph Visualization");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(900, 700); // Set a larger size here
        frame.setVisible(true);

        return frame;
    }

    private static class Edge {
        int from;
        int to;

        Edge(int from, int to) {
            this.from = from;
            this.to = to;
        }

        @Override
        public String toString() {
            return "Edge{" + "from=" + from + ", to=" + to + '}';
        }
    }
}

//////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////

package demo;

import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.wrapper.AgentController;
import jade.wrapper.ContainerController;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class NodeAgent extends Agent {

    private double x, y;
    private List<Integer> neighbors = new ArrayList<>();
    private Set<String> receivedMessages = new HashSet<>();
    private List<Coordinate> subAgentCoordinates = new ArrayList<>();
    List<Edge> edgeList = new ArrayList<>();
    private WebSocketJavaClient webSocketClient;
    private int nodeAgentId;
    private int num_agents = 2;
    

    protected void setup() {
        Object[] args = getArguments();
        if (args != null && args.length > 0) {
        	nodeAgentId = (int) args[0]; // Pass busId as an argument
        } else {
            // Define the regular expression pattern to match "NodeAgent" followed by a
            // number
            Pattern pattern = Pattern.compile("NodeAgent(\\d+)");
            Matcher matcher = pattern.matcher(getAID().getName());
            if (matcher.find()) {
                // Extract the number part
            	nodeAgentId = Integer.parseInt(matcher.group(1));
            } else {
                System.out.println("NodeAgent ID not found.");
            }
        }

        x = Math.random() * 10;
        y = Math.random() * 10;

        System.out.println(getAID().getName() + " is ready at (" + x + ", " + y + ") with BusId:" + nodeAgentId + " .");

        createSubAgents();
        sendCoordinatesToMaster();
        initWebSocketClient();
        addBehaviour(new HandleIncomingMessagesBehaviour());
    }

    private void sendCoordinatesToMaster() {
        ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
        AID masterAID = new AID("MasterAgent", AID.ISLOCALNAME);
        msg.addReceiver(masterAID);
        StringBuilder content = new StringBuilder("COORD:" + getAID().getLocalName() + "," + x + "," + y);
        for (Coordinate coord : subAgentCoordinates) {
            content.append(";SUBCOORD:").append(coord.name).append(",").append(coord.x).append(",").append(coord.y);
        }
        msg.setContent(content.toString());
        send(msg);
    }

    private void createSubAgents() {
        try {
            ContainerController container = getContainerController();
            int num_sub_agents = 2;
            for (int i = 0; i < num_sub_agents; i++) {
                String subAgentName = "SubAgent" + getAID().getLocalName() + "_" + i;
                Coordinate subCoord = new Coordinate(subAgentName, x + Math.random(), y + Math.random());
                subAgentCoordinates.add(subCoord);
                Object[] subAgentArgs = { getAID().getLocalName(), subCoord.x, subCoord.y };
                AgentController agent = container.createNewAgent(subAgentName, "demo.SubAgent", subAgentArgs);
                agent.start();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void initWebSocketClient() {
        try {
            webSocketClient = new WebSocketJavaClient(new URI("ws://172.16.9.247:8765"), nodeAgentId, this);
            webSocketClient.connect();
        } catch (URISyntaxException e) {
            e.printStackTrace();
        }
    }

    private class HandleIncomingMessagesBehaviour extends CyclicBehaviour {
        public void action() {
            ACLMessage msg = receive();
            if (msg != null) {
                String content = msg.getContent();
                String senderName = msg.getSender().getLocalName();
                String messageID = senderName + content;

                if (msg.getPerformative() == ACLMessage.INFORM) {
                    if (content.startsWith("GRAPH:")) {
                        handleGraphMessage(content);
                    } else if (content.startsWith("SUB:")) {
                        handleSubAgentCoordinatesMessage(content);
                    }
                } else if (msg.getPerformative() == ACLMessage.REQUEST) {
                    if (content.equals("UNICAST")) {
                        chooseReceiverAndSendMessage();
                    }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("MSG:")) {
//                    System.out.println("NODE AGENT: " + msg);
                    String messageContent = content.substring("MSG:".length());
                    String pathStr = content.substring(content.indexOf("PATH:") + "PATH:".length());

                    List<Integer> path;
                    if (pathStr.equals("[]")) {
                        path = new ArrayList<>();
                    } else {
                        String[] pathParts = pathStr.substring(1, pathStr.length() - 1).split(", ");
                        path = Arrays.stream(pathParts)
                                     .map(Integer::parseInt)
                                     .collect(Collectors.toList());
                    }

                    propagateMessage(path, messageContent);
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("BROADCAST:")) {
                    if (!receivedMessages.contains(messageID)) {
                        receivedMessages.add(messageID);

                        // Extract message content
                        String messageContent = content.substring("BROADCAST:".length());

                        System.out.println(getAID().getLocalName() + " received message from " + senderName + ": " + messageContent);
                        forwardMessageToNeighbors(msg);
                        sendAcknowledgement(msg);
                    } else {
                        System.out.println(getAID().getLocalName() + " already received this message, not forwarding.");
                    }
                }

            } else {
                block();
            }
        }
    }
    

        private void chooseReceiverAndSendMessage() {
            Random random = new Random();
            int receiverId;
            do {
                receiverId = random.nextInt(num_agents) + 1; // assuming totalNodes is the number of NodeAgents
            } while (receiverId == nodeAgentId);

            int senderId = nodeAgentId;
            System.out.println(getAID().getLocalName() + " chose receiver NodeAgent" + receiverId);
            
            List<Integer> shortestPath = findShortestPath(senderId, receiverId);
            if (shortestPath != null) {
            	propagateMessage(shortestPath, "Hello from NodeAgent" + senderId + " to NodeAgent" + receiverId);
            } else {
                System.out.println("No path found from NodeAgent" + senderId + " to NodeAgent" + receiverId);
            }
        }

        private List<Integer> findShortestPath(int start, int end) {
            // Build adjacency list using edgeList
            Map<Integer, List<Integer>> adjacencyList = new HashMap<>();
            for (Edge edge : edgeList) {
                adjacencyList.computeIfAbsent(edge.from, k -> new ArrayList<>()).add(edge.to);
                adjacencyList.computeIfAbsent(edge.to, k -> new ArrayList<>()).add(edge.from); // Assuming bidirectional edges
            }

            // BFS to find the shortest path
            Map<Integer, Integer> parentMap = new HashMap<>();
            Queue<Integer> queue = new LinkedList<>();
            Set<Integer> visited = new HashSet<>();

            queue.add(start);
            visited.add(start);

            while (!queue.isEmpty()) {
                int current = queue.poll();
                if (current == end) {
                    return reconstructPath(parentMap, start, end);
                }

                for (int neighbor : adjacencyList.getOrDefault(current, new ArrayList<>())) {
                    if (!visited.contains(neighbor)) {
                        queue.add(neighbor);
                        visited.add(neighbor);
                        parentMap.put(neighbor, current);
                    }
                }
            }
            return null; // No path found
        }

        private List<Integer> reconstructPath(Map<Integer, Integer> parentMap, int start, int end) {
            List<Integer> path = new ArrayList<>();
            Integer currentNode = end;

            while (currentNode != null) {
                if (currentNode != start) { // Exclude the start node from the path
                    path.add(0, currentNode);
                }
                currentNode = parentMap.get(currentNode);
            }

            if (!path.isEmpty() && path.get(0) == start) {
                path.remove(0); // Remove the start node if it's the first element
            }

            return path.isEmpty() ? null : path; // Return null if no valid path found
        }


        private void propagateMessage(List<Integer> path, String messageContent) {
            if (path == null) {
                System.out.println("Path is null. Unable to propagate message: " + messageContent);
                return;
            }

            if (path.isEmpty()) {
                // This means the current agent is the final destination
                System.out.println(getAID().getLocalName() + " received message: " + messageContent);
                return;
            }

            int nextNode = path.remove(0); // Get and remove the first node in the path

            ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
            AID recNode = new AID("NodeAgent" + nextNode, AID.ISLOCALNAME);
            msg.addReceiver(recNode);
            msg.setContent("MSG:" + messageContent + ";PATH:" + path.toString());
            send(msg);

            System.out.println(getAID().getLocalName() + " forwards message to NodeAgent" + nextNode);
        }
    

        
        private void handleGraphMessage(String content) {
            String graphContent = content.substring("GRAPH:".length());
            parseGraphDetails(graphContent);
            System.out.println(getAID().getName() + " received graph details and found neighbors: " + neighbors);
        }

        private void parseGraphDetails(String graphContent) {
            String[] edges = graphContent.split(";");
            for (String edgeStr : edges) {
                String[] parts = edgeStr.split("->");
                if (parts.length == 2) {
                    int from = Integer.parseInt(parts[0].substring(parts[0].lastIndexOf(':') + 1));
                    int to = Integer.parseInt(parts[1]);
                    edgeList.add(new Edge(from, to));
                }
            }
            findNeighbors(edgeList);
        }

        private void findNeighbors(List<Edge> edgeList) {
            neighbors.clear();
            for (Edge edge : edgeList) {
                if (edge.from == nodeAgentId) {
                    if (!neighbors.contains(edge.to) && edge.to != nodeAgentId) {
                        neighbors.add(edge.to);
                    }
                }
            }
        }

        private class Edge {
            int from;
            int to;

            Edge(int from, int to) {
                this.from = from;
                this.to = to;
            }
        }
    
//    private void handleNeighborsMessage(String content) {
//        String neighborsContent = content.substring("NEIGHBOURS:".length());
//        neighbors = parseNeighbors(neighborsContent);
//        System.out.println(getAID().getName() + " received neighbors: " + neighbors);
//    }

    private void handleSubAgentCoordinatesMessage(String content) {
        String[] parts = content.substring("SUB:".length()).split(",");
        String subAgentName = parts[0];
        double subX = Double.parseDouble(parts[1]);
        double subY = Double.parseDouble(parts[2]);
        System.out.println(subAgentName + " is active at: (" + subX + ", " + subY + ")");
    }

    // private void handleDataMessage(String content) {
    // try {
    // JSONObject jsonObject = new JSONObject(content);
    // System.out.println("NODEAGENT DEBUG: " + jsonObject);
    // String datetime = jsonObject.getString("datetime");
    // String voltage = jsonObject.getString("voltage");
    // String current = jsonObject.getString("current");
    // String power = jsonObject.getString("power");
    // String frequency = jsonObject.getString("frequency");
    //
    // System.out.println("Data received - Datetime: " + datetime + ", Voltage: " +
    // voltage + ", Current: " + current + ", Power: " + power + ", Frequency" +
    // frequency);
    // } catch (Exception e) {
    // e.printStackTrace();
    // }
    // }

//    private List<Integer> parseNeighbors(String content) {
//        List<Integer> neighborList = new ArrayList<>();
//        try {
//            content = content.trim();
//            if (!content.isEmpty()) {
//                String[] parts = content.split(",");
//                for (String part : parts) {
//                    String neighborStr = part.replaceAll("\\D+", "");
//                    if (!neighborStr.isEmpty()) {
//                        int neighbor = Integer.parseInt(neighborStr);
//                        neighborList.add(neighbor);
//                    }
//                }
//            }
//        } catch (NumberFormatException e) {
//            System.err.println("Error parsing neighbors: " + e.getMessage());
//        }
//        return neighborList;
//    }

    private void forwardMessageToNeighbors(ACLMessage receivedMsg) {
        for (int neighbor : neighbors) {
            ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
            AID recNode = new AID("NodeAgent" + neighbor, AID.ISLOCALNAME);
            msg.addReceiver(recNode);
            msg.setContent(receivedMsg.getContent());
            send(msg);
        }
    }

    private void sendAcknowledgement(ACLMessage originalMsg) {
        ACLMessage ack = new ACLMessage(ACLMessage.INFORM);
        ack.addReceiver(new AID("MasterAgent", AID.ISLOCALNAME));
        ack.setContent("ACK:" + getAID().getLocalName());
        send(ack);
    }

    protected void takeDown() {
        System.out.println("Node Agent " + getAID().getName() + " is shutting down.");
        if (webSocketClient != null && webSocketClient.isOpen()) {
            webSocketClient.close();
        }
    }

    private static class Coordinate {
        String name;
        double x, y;

        Coordinate(String name, double x, double y) {
            this.name = name;
            this.x = x;
            this.y = y;
        }
    }
}
