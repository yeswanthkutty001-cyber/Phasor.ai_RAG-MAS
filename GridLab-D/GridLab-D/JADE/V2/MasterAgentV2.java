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
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.Property;
import jade.domain.FIPAAgentManagement.ServiceDescription;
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

import java.io.BufferedReader;
import java.io.FileReader;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.io.IOException;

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
    private String dssFilePath = "C:/Users/FORSH/Desktop/OpenDSS/Project/i9.dss";
    private static Map<String, BusDetails> busConnections = new HashMap<>();
    private String transformerGroupName = "None"; // Initialize with "None"
    private int num_agents = 3;

    protected void setup() {
        System.out.println("Master Agent " + getAID().getName() + " is ready.");

        // Create "num_agents" NodeAgents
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
        // addBehaviour(new jade.core.behaviours.WakerBehaviour(this, 3000) {
        // protected void onWake() {
        // randomlyChooseSenderNode();
        //// System.out.println("MASTER AGENT: " + nodeStatus);
        //// checkNodeColor("NodeAgent1");
        // }
        // });
        //
        // addBehaviour(new jade.core.behaviours.WakerBehaviour(this, 1000) {
        // protected void onWake() {
        // randomlyCreateMulticastGroup();
        // }
        // });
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
                String color = (String) graph.getCellStyle(cell).get(mxConstants.STYLE_FILLCOLOR);
                // System.out.println("Current color of " + nodeName + ": " + color);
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
                    // System.out.println("Changed color of " + nodeName + " to " + colorHex);
                    checkNodeColor(nodeName); // Verify the color change
                    break;
                }
            }
        } finally {
            graph.getModel().endUpdate();
            refreshGraph(); // Refresh the graph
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
                            // System.out.println(
                            // "MasterAgent received coordinates from " + senderName + ": (" + x + ", " + y
                            // + ")");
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
                    if (nodeCoordinates.size() == num_agents + 1) {
                        // Perform actions when all coordinates are received
                        processCoordinates();
                    }

                    // Update the visualization immediately
                    visualizeGraph();

                } else if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("DATA:")) {
                    // Handle data messages
                    String[] dataParts = msg.getContent().substring(5).split(",");

                    if (dataParts.length >= 8) { // Ensure all required data parts are present
                        String busId = dataParts[0].split(":")[1].trim();
                        String datetime = dataParts[1].substring(dataParts[1].indexOf(":") + 1).trim(); // Include both
                                                                                                        // date and time

                        // Extract and format voltage and angle data
                        double vaMag = Double.parseDouble(dataParts[2].split(":")[1].trim());
                        double vaAng = Double.parseDouble(dataParts[3].split(":")[1].trim());
                        double vbMag = Double.parseDouble(dataParts[4].split(":")[1].trim());
                        double vbAng = Double.parseDouble(dataParts[5].split(":")[1].trim());
                        double vcMag = Double.parseDouble(dataParts[6].split(":")[1].trim());
                        double vcAng = Double.parseDouble(dataParts[7].split(":")[1].trim());

                        // Format values to 2 decimal places
                        String vaMagFormatted = String.format("%.2f", vaMag);
                        String vaAngFormatted = String.format("%.2f", vaAng);
                        String vbMagFormatted = String.format("%.2f", vbMag);
                        String vbAngFormatted = String.format("%.2f", vbAng);
                        String vcMagFormatted = String.format("%.2f", vcMag);
                        String vcAngFormatted = String.format("%.2f", vcAng);

                        datetime = datetime.replace("T", " ");

                        // Mapping busId to nodeAgentId
                        int busIndex = Integer.parseInt(busId.replace("bus", "")) - 1;
                        String nodeAgentId = "NodeAgent" + busIndex;

                        // Update the data within the container of the corresponding nodeAgent
                        Object containerVertex = containerObjects.get(nodeAgentId + "_container");
                        if (containerVertex != null) {
                            String dataText = String.format("%s\nVa (kV): %s, %s\nVb (kV): %s, %s\nVc (kV): %s, %s",
                                    datetime,
                                    vaMagFormatted, vaAngFormatted,
                                    vbMagFormatted, vbAngFormatted,
                                    vcMagFormatted, vcAngFormatted);
                            graph.getModel().setValue(containerVertex, dataText);
                        }
                    }
                } else if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("ACK:")) {
                    // Handle acknowledgment messages
                    // System.out.println("Received acknowledgment from " + senderName);
                    updateNodeStatus(senderName, true); // Update node status to green
                }
            } else {
                block();
            }
        }
    }

    private void randomlyCreateMulticastGroup() {
        Random random = new Random();
        Set<Integer> chosenIndexes = new HashSet<>();
        List<AID> initialMembers = new ArrayList<>();

        while (chosenIndexes.size() < 3) {
            int index = random.nextInt(num_agents) + 1; // Ensure indexes are within the range
            if (!chosenIndexes.contains(index)) {
                chosenIndexes.add(index);
                initialMembers.add(new AID("NodeAgent" + index, AID.ISLOCALNAME));
            }
        }

        String groupName = "RandomGroup";

        // Create the multicast group with the randomly chosen members
        createMulticastGroup(groupName, initialMembers);

        // Randomly choose a NodeAgent not in the multicast group
        int chosenNodeId;
        do {
            chosenNodeId = random.nextInt(num_agents) + 1;
        } while (chosenIndexes.contains(chosenNodeId));

        AID chosenNodeAID = new AID("NodeAgent" + chosenNodeId, AID.ISLOCALNAME);

        // Send a message to the chosen NodeAgent with the multicast group name
        ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
        msg.addReceiver(chosenNodeAID);
        msg.setContent("MULTICAST: " + groupName);
        send(msg);
        System.out.println("\nMASTER AGENT: Sending message to " + chosenNodeAID.getLocalName() + ": " + "MULTICAST: "
                + groupName);
    }

    private void createMulticastGroup(String groupName, List<AID> initialMembers) {
        try {
            DFAgentDescription dfd = new DFAgentDescription();
            dfd.setName(getAID());
            ServiceDescription sd = new ServiceDescription();
            sd.setType(groupName);
            sd.setName(groupName);

            // Add the initial members to the service description
            for (AID member : initialMembers) {
                sd.addProperties(new Property("member", member.getLocalName()));
            }

            dfd.addServices(sd);
            DFService.register(this, dfd);

            // Print the creation of the multicast group and its members
            System.out.println("\nMulticast group '" + groupName + "' created with the following agents:");
            for (AID member : initialMembers) {
                System.out.println(" - " + member.getName());
            }
            System.out.println();
            // Verify the creation of the multicast group
            // getMulticastGroupMembers(groupName);

        } catch (FIPAException e) {
            e.printStackTrace();
        }
    }

    private void addAgentToMulticastGroup(String groupName, AID agent) {
        try {
            // Create a template to find the multicast group
            DFAgentDescription template = new DFAgentDescription();
            ServiceDescription sd = new ServiceDescription();
            sd.setType(groupName);
            template.addServices(sd);

            // Search for the multicast group
            DFAgentDescription[] result = DFService.search(this, template);
            if (result.length > 0) {
                DFAgentDescription dfAd = result[0];
                Iterator<ServiceDescription> serviceDescriptions = dfAd.getAllServices();

                while (serviceDescriptions.hasNext()) {
                    ServiceDescription serviceDesc = serviceDescriptions.next();

                    // Register the updated description
                    ServiceDescription updatedServiceDesc = new ServiceDescription();
                    updatedServiceDesc.setType(groupName);
                    updatedServiceDesc.setName(groupName);

                    // Create new DFAgentDescription for updated group
                    DFAgentDescription updatedDfAd = new DFAgentDescription();
                    updatedDfAd.setName(getAID());
                    updatedDfAd.addServices(updatedServiceDesc);

                    // Deregister the old description
                    DFService.deregister(this);

                    // Register the new description with the updated group
                    DFService.register(this, updatedDfAd);

                    System.out.println("Added " + agent.getLocalName() + " to multicast group '" + groupName + "'");
                    return; // Exit after successfully adding
                }
            } else {
                System.out.println("Multicast group '" + groupName + "' not found.");
            }
        } catch (FIPAException e) {
            e.printStackTrace();
        }
    }

    private void removeAgentFromMulticastGroup(String groupName, AID agent) {
        try {
            // Create a template to find the multicast group
            DFAgentDescription template = new DFAgentDescription();
            ServiceDescription sd = new ServiceDescription();
            sd.setType(groupName);
            template.addServices(sd);

            // Search for the multicast group
            DFAgentDescription[] result = DFService.search(this, template);
            if (result.length > 0) {
                DFAgentDescription dfAd = result[0];
                Iterator<ServiceDescription> serviceDescriptions = dfAd.getAllServices();

                while (serviceDescriptions.hasNext()) {
                    ServiceDescription serviceDesc = serviceDescriptions.next();

                    // Register the updated description
                    ServiceDescription updatedServiceDesc = new ServiceDescription();
                    updatedServiceDesc.setType(groupName);
                    updatedServiceDesc.setName(groupName);

                    // Create new DFAgentDescription for updated group
                    DFAgentDescription updatedDfAd = new DFAgentDescription();
                    updatedDfAd.setName(getAID());
                    updatedDfAd.addServices(updatedServiceDesc);

                    // Deregister the old description
                    DFService.deregister(this);

                    // Register the new description with the updated group
                    DFService.register(this, updatedDfAd);

                    System.out.println("Removed " + agent.getLocalName() + " from multicast group '" + groupName + "'");
                    return; // Exit after successfully removing
                }
            } else {
                System.out.println("Multicast group '" + groupName + "' not found.");
            }
        } catch (FIPAException e) {
            e.printStackTrace();
        }
    }

    private List<AID> getMulticastGroupMembers(String groupName) {
        List<AID> members = new ArrayList<>();
        try {
            // Create a template to find the multicast group
            DFAgentDescription template = new DFAgentDescription();
            ServiceDescription sd = new ServiceDescription();
            sd.setType(groupName);
            template.addServices(sd);

            // Search for the multicast group
            DFAgentDescription[] result = DFService.search(this, template);
            if (result.length > 0) {
                DFAgentDescription dfAd = result[0];
                Iterator<ServiceDescription> serviceDescriptions = dfAd.getAllServices();

                while (serviceDescriptions.hasNext()) {
                    ServiceDescription serviceDesc = serviceDescriptions.next();

                    // Print the service name and type
                    System.out.println(
                            "Service Name: " + serviceDesc.getName() + ", Service Type: " + serviceDesc.getType());

                    // Get and print the members of the multicast group
                    for (Iterator<Property> e = serviceDesc.getAllProperties(); e.hasNext();) {
                        Property prop = e.next();
                        if (prop.getName().equals("member")) {
                            // Ensure the property value is an AID
                            Object value = prop.getValue();
                            if (value instanceof AID) {
                                AID member = (AID) value;
                                members.add(member);
                                System.out.println("NodeAgent: " + member.getName());
                            } else if (value instanceof String) {
                                // If the value is a String, create a new AID from it
                                AID member = new AID((String) value, AID.ISLOCALNAME);
                                members.add(member);
                                System.out.println("NodeAgent: " + member.getName());
                            } else {
                                System.out.println("Unexpected member type: " + value.getClass().getName());
                            }
                        }
                    }
                }
            } else {
                System.out.println("Multicast group '" + groupName + "' not found.");
            }
        } catch (FIPAException e) {
            e.printStackTrace();
        }
        return members;
    }

    public static void processDSS(String filePath) {
        try {
            // Read the DSS script from the file
            List<String> dssLines = readDSSFile(filePath);

            // Parse the DSS script
            busConnections = parseDSS(dssLines);

            // Manually adjust connections
            adjustBusConnections(busConnections);

            // Filter and print the bus details
            printFilteredBusDetails(busConnections);

        } catch (IOException e) {
            System.err.println("Error reading the DSS file: " + e.getMessage());
        }

    }

    private static List<String> readDSSFile(String filePath) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(filePath))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line.trim());
            }
        }
        return lines;
    }

    private static Map<String, BusDetails> parseDSS(List<String> dssLines) {
        Map<String, BusDetails> busConnections = new HashMap<>();

        for (String line : dssLines) {
            if (line.startsWith("New Line.")) {
                parseLine(line, busConnections);
            } else if (line.startsWith("New Transformer.")) {
                parseTransformer(line, busConnections);
            } else if (line.startsWith("New Circuit.") || line.startsWith("New Vsource.")) {
                parseSource(line, busConnections);
            } else if (line.startsWith("New Load.")) {
                parseLoad(line, busConnections);
            }
        }

        return busConnections;
    }

    private static void parseLine(String line, Map<String, BusDetails> busConnections) {
        String[] parts = line.split(" ");
        String lineName = parts[1];
        String bus1 = parts[2].split("=")[1];
        String bus2 = parts[3].split("=")[1];
        addConnection(busConnections, bus1, bus2, lineName);
    }

    private static void parseTransformer(String line, Map<String, BusDetails> busConnections) {
        String[] parts = line.split(" ");
        String transformerName = parts[1];
        String[] buses = line.split("Buses=\\[")[1].split("\\]")[0].split(", ");
        String bus1 = buses[0];
        String bus2 = buses[1];
        addConnection(busConnections, bus1, bus2, transformerName);
    }

    private static void parseSource(String line, Map<String, BusDetails> busConnections) {
        String[] parts = line.split(" ");
        String sourceName = parts[1];
        String bus = parts[2].split("=")[1];
        busConnections.putIfAbsent(bus, new BusDetails());
        busConnections.get(bus).sources.add(sourceName);
    }

    private static void parseLoad(String line, Map<String, BusDetails> busConnections) {
        String[] parts = line.split(" ");
        String loadName = parts[1];
        String bus = parts[2].split("=")[1];
        busConnections.putIfAbsent(bus, new BusDetails());
        busConnections.get(bus).loads.add(loadName);
    }

    private static void addConnection(Map<String, BusDetails> busConnections, String bus1, String bus2,
            String objectName) {
        if (isValidBus(bus1) && isValidBus(bus2)) {
            busConnections.putIfAbsent(bus1, new BusDetails());
            busConnections.putIfAbsent(bus2, new BusDetails());

            busConnections.get(bus1).connectedBuses.add(bus2);
            busConnections.get(bus2).connectedBuses.add(bus1);

            busConnections.get(bus1).connectedObjects.add(objectName);
            busConnections.get(bus2).connectedObjects.add(objectName);
        }
    }

    private static boolean isValidBus(String bus) {
        return bus.matches("Bus[1-9]");
    }

    // Manually adjust the bus connections
    private static void adjustBusConnections(Map<String, BusDetails> busConnections) {
        // Remove Bus2 from Bus5
        if (busConnections.containsKey("Bus5")) {
            busConnections.get("Bus5").connectedBuses.remove("Bus2");
            busConnections.get("Bus5").connectedObjects.remove("Transformer.T2");
        }

        // Add Bus2 to Bus7
        if (busConnections.containsKey("Bus7")) {
            busConnections.get("Bus7").connectedBuses.add("Bus2");
            busConnections.get("Bus7").connectedObjects.add("Transformer.T2");
        }

        // Add Bus7 to Bus2's connections
        if (busConnections.containsKey("Bus2")) {
            busConnections.get("Bus2").connectedBuses.add("Bus7");
        }
    }

    private static void printFilteredBusDetails(Map<String, BusDetails> busConnections) {
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String bus = entry.getKey();
            if (isValidBus(bus)) {
                BusDetails details = entry.getValue();

                System.out.println(bus + " is connected to buses: " + String.join(", ", details.connectedBuses));
                System.out.println(bus + " is connected via objects: " + String.join(", ", details.connectedObjects));
                System.out.println(bus + " has sources: " + String.join(", ", details.sources));
                System.out.println(bus + " has loads: " + String.join(", ", details.loads));
                System.out.println();
            }
        }
    }

    private void createTransformerMulticastGroup(Map<String, BusDetails> busConnections) {
        List<String> busNames = new ArrayList<>();

        // Iterate through busConnections to find buses connected to transformers
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String bus = entry.getKey();
            BusDetails details = entry.getValue();

            for (String object : details.connectedObjects) {
                if (object.startsWith("Transformer.")) {
                    busNames.add(bus);
                    break; // Add the bus only once per transformer
                }
            }
        }

        // Sort the bus names to ensure the lower bus_id is selected
        busNames.sort(Comparator.comparingInt(this::extractBusId));

        // Filter out buses with the same transformer, keeping only the lower bus_id
        List<String> multicastMembers = new ArrayList<>();
        Set<String> usedTransformers = new HashSet<>();

        for (String bus : busNames) {
            BusDetails details = busConnections.get(bus);

            for (String object : details.connectedObjects) {
                if (object.startsWith("Transformer.") && !usedTransformers.contains(object)) {
                    multicastMembers.add(bus);
                    usedTransformers.add(object);
                }
            }
        }

        // Convert the bus names to AID objects
        List<AID> agentIDs = new ArrayList<>();
        for (String bus : multicastMembers) {
            AID agentID = new AID("NodeAgent" + extractBusId(bus), AID.ISLOCALNAME);
            agentIDs.add(agentID);
        }

        // Create the multicast group
        if (!agentIDs.isEmpty()) {
            transformerGroupName = "TransformerMulticast";
            createMulticastGroup("TransformerMulticast", agentIDs);
        }
    }

    private int extractBusId(String busName) {
        // Extract the numerical part of the bus name (e.g., "Bus4" -> 4)
        return Integer.parseInt(busName.replace("Bus", ""));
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
        System.out.println();

        processDSS(dssFilePath);
        // Send neighbors to each NodeAgent
        createTransformerMulticastGroup(busConnections);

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

        // System.out.println("MasterAgent sent message to " + randomNode);

    }

    private void sendNeighbors() {
        // Build edge details
        StringBuilder edgeDetails = new StringBuilder();
        for (Edge edge : finalEdges) {
            edgeDetails.append("EDGE:").append(edge.from + 1).append("->").append(edge.to + 1).append(",");
        }

        if (edgeDetails.length() > 0) {
            edgeDetails.setLength(edgeDetails.length() - 1);
        }

        // Send message to each node agent with only the specific bus details
        for (String nodeName : nodeCoordinates.keySet()) {
            String busName = "Bus" + nodeName.replace("NodeAgent", "");

            // Retrieve the specific bus details
            BusDetails busDetails = busConnections.get(busName);
            StringBuilder busDetailsString = new StringBuilder();

            if (busDetails != null) {
                busDetailsString.append(busName).append(" Details:")
                        .append("[Connected Buses:").append(String.join(", ", busDetails.connectedBuses)).append("] ")
                        .append("[Lines:").append(String.join(", ", busDetails.connectedObjects)).append("] ")
                        .append("[Sources:").append(String.join(", ", busDetails.sources)).append("] ")
                        .append("[Loads:").append(String.join(", ", busDetails.loads)).append("]");
            }

            // Send the specific bus details, edge details, and Transformer Multicast group
            // name to the node agent
            ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
            msg.addReceiver(new AID(nodeName, AID.ISLOCALNAME));
            msg.setContent("GRAPH:" + edgeDetails.toString() + ";BUS_DETAILS:" + busDetailsString.toString()
                    + ";TRANSFORMER_MULTICAST:" + transformerGroupName);
            send(msg);
            System.out.println("DEBUG: " + msg);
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
        // System.out.println("\nMASTER AGENT: Sending Unicast to NodeAgent" +
        // randomSenderId);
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

    // Class to hold the details of bus connections
    static class BusDetails {
        Set<String> connectedBuses = new LinkedHashSet<>();
        Set<String> connectedObjects = new LinkedHashSet<>();
        List<String> sources = new ArrayList<>();
        List<String> loads = new ArrayList<>();
    }

}