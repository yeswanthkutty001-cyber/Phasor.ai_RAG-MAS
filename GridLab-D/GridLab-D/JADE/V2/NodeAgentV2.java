package demo;

import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.Property;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.wrapper.AgentController;
import jade.wrapper.ContainerController;
import java.util.*;
import java.util.stream.Collectors;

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
import java.util.Iterator;
import java.util.LinkedList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NodeAgent extends Agent {

    private double x, y;
    private List<Integer> neighbors = new ArrayList<>();
    private Set<String> receivedMessages = new HashSet<>();
    private List<Coordinate> subAgentCoordinates = new ArrayList<>();
    private List<Edge> edgeList = new ArrayList<>();
    private WebSocketJavaClient webSocketClient;
    private String transformerMulticast;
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
            webSocketClient = new WebSocketJavaClient(new URI("ws://192.168.87.233:8765"), nodeAgentId, this);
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
                    // Extract message content and path
                    int pathIndex = content.indexOf(";PATH:");
                    if (pathIndex != -1) {
                        // Extract message content
                        String messageContent = content.substring("MSG:".length(), pathIndex);

                        // Extract path string
                        String pathStr = content.substring(pathIndex + ";PATH:".length());

                        // Parse path into List<Integer>
                        List<Integer> path;
                        if (pathStr.equals("[]")) {
                            path = new ArrayList<>();
                        } else {
                            String[] pathParts = pathStr.substring(1, pathStr.length() - 1).split(", ");
                            path = Arrays.stream(pathParts)
                                    .map(Integer::parseInt)
                                    .collect(Collectors.toList());
                        }

                        System.out.println("NODE: " + messageContent);
                        propagateMessage(path, messageContent);
                    } else {
                        // Handle error if ";PATH:" is not found
                        System.out.println("Invalid message format. Missing ';PATH:'");
                    }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("MULTICAST:")) {
                    if (!receivedMessages.contains(messageID)) {
                        receivedMessages.add(messageID);

                        // Extract multicast group name
                        String groupName = content.substring("MULTICAST:".length()).trim();

                        // Process multicast message
                        processMulticastMessage(groupName);
                    } else {
                        // Optionally log or handle duplicate message
                        System.out.println(
                                getAID().getLocalName() + " already received this multicast message, not processing.");
                    }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("IPMSG:")) {
                    if (!receivedMessages.contains(messageID)) {
                        receivedMessages.add(messageID);

                        // Extract message content and node-specific data
                        int pathIndex = content.indexOf(";PATH:");
                        int goalIndex = content.indexOf(";GOAL:");
                        if (pathIndex != -1 && goalIndex != -1) {
                            // Extract message content
                            String messageContent = content.substring("IPMSG:".length(), goalIndex);

                            // Extract node-specific data string
                            String goalDataStr = content.substring(goalIndex + ";GOAL:".length(), pathIndex).trim();
                            String nodeDataStr = content.substring(pathIndex + ";PATH:".length()).trim();

                            // Check if the path is empty "{}"
                            if (nodeDataStr.equals("{}")) {
                                System.out.println("Multicast transmission complete. No more forwarding.");
                                return; // Exit the method to stop further processing
                            }

                            // Parse node-specific data into Map<Integer, Set<Integer>>
                            Map<Integer, Set<Integer>> nodeSpecificData = parseNodeSpecificData(nodeDataStr);

                            // Parse goal data into Set<Integer>
                            Set<Integer> multicastNodes = Arrays
                                    .stream(goalDataStr.replace("[", "").replace("]", "").split(", "))
                                    .map(Integer::parseInt)
                                    .collect(Collectors.toSet());

                            // Call multicastPropagate to forward message
                            multicastPropagate(nodeSpecificData, multicastNodes, messageContent);
                        } else {
                            // Handle error if ";PATH:" or ";GOAL:" is not found
                            System.out.println("Invalid IP message format. Missing ';PATH:' or ';GOAL:'");
                        }
                    } else {
                        // Optionally log or handle duplicate message
                        System.out.println(
                                getAID().getLocalName() + " already received this IP message, not processing.");
                    }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("BROADCAST:")) {
                    if (!receivedMessages.contains(messageID)) {
                        receivedMessages.add(messageID);

                        // Extract message content
                        // String messageContent = content.substring("BROADCAST:".length());

                        forwardMessageToNeighbors(msg);
                        sendAcknowledgement(msg);
                    } else {
                        // Optionally log or handle duplicate message
                        // System.out.println(getAID().getLocalName() + " already received this message,
                        // not forwarding.");
                    }
                }
            } else {
                block();
            }
        }
    }

    // Helper method to parse node-specific data string into a map
    private Map<Integer, Set<Integer>> parseNodeSpecificData(String nodeDataStr) {
        Map<Integer, Set<Integer>> nodeSpecificData = new HashMap<>();

        // Remove the curly braces from the start and end
        nodeDataStr = nodeDataStr.replace("{", "").replace("}", "");

        // Split the data into entries
        String[] entries = nodeDataStr.split(", (?=\\d+=)");

        for (String entry : entries) {
            // Split entry into node and neighbors part
            String[] parts = entry.split("=");
            int node = Integer.parseInt(parts[0].trim());
            String[] neighborsStr = parts[1].trim().replace("[", "").replace("]", "").split(", ");
            Set<Integer> neighbors = Arrays.stream(neighborsStr)
                    .map(Integer::parseInt)
                    .collect(Collectors.toSet());
            nodeSpecificData.put(node, neighbors);
        }

        return nodeSpecificData;
    }

    // New method to propagate messages based on node-specific data
    private void multicastPropagate(Map<Integer, Set<Integer>> nodeSpecificData, Set<Integer> multicastNodes,
            String messageContent) {
        int nodeAgentId = Integer.parseInt(getAID().getLocalName().replace("NodeAgent", ""));

        // Update the goal list
        Set<Integer> updatedGoalList = new HashSet<>(multicastNodes);
        boolean isGoalNode = updatedGoalList.contains(nodeAgentId);

        // Check if the current node is a goal node
        if (isGoalNode) {
            System.out.println("Goal node message received at NodeAgent" + nodeAgentId);
            updatedGoalList.remove(nodeAgentId); // Remove the goal node from the list
        }

        // Check if the current node is in the node-specific data
        if (nodeSpecificData.containsKey(nodeAgentId)) {
            Set<Integer> neighbors = nodeSpecificData.get(nodeAgentId);

            // Update the path by removing the current node from the paths
            Map<Integer, Set<Integer>> updatedNodeSpecificData = new HashMap<>(nodeSpecificData);

            updatedNodeSpecificData.remove(nodeAgentId);
            if (updatedNodeSpecificData.isEmpty()) {
                System.out.println("Updated Node-Specific Data: " + updatedNodeSpecificData);
            }

            // Forward the message to neighbors
            for (int toNode : neighbors) {
                // Construct the updated message with the new path and goal
                String updatedMessage = "IPMSG:" + messageContent + ";GOAL: " + updatedGoalList.toString() + ";PATH: "
                        + updatedNodeSpecificData.toString();

                // Create and send the ACL message
                ACLMessage message = new ACLMessage(ACLMessage.PROPAGATE);
                message.setContent(updatedMessage);
                message.addReceiver(new AID("NodeAgent" + toNode, AID.ISLOCALNAME));
                send(message);

                System.out.println("Forwarded message to NodeAgent" + toNode + ": " + updatedMessage);
            }
        } else {
            // Print this message only if the node is not a goal node
            if (!isGoalNode) {
                System.out.println("No node-specific data for current node ID " + nodeAgentId);
            }
        }
    }

    private void createMulticastGroup(String groupName, List<AID> initialMembers) {
        ServiceDescription sd = new ServiceDescription();
        sd.setType(groupName);
        sd.setName(groupName);

        DFAgentDescription dfAd = new DFAgentDescription();
        dfAd.setName(getAID());
        dfAd.addServices(sd);

        try {
            DFService.register(this, dfAd);

            // Register initial members
            for (AID member : initialMembers) {
                addAgentToMulticastGroup(groupName, member);
            }

            System.out.println("Multicast group '" + groupName + "' created with members: " + initialMembers);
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

    private void chooseReceiverAndSendMessage() {
        Random random = new Random();
        int receiverId;
        do {
            receiverId = random.nextInt(num_agents) + 1; // assuming totalNodes is the number of NodeAgents
        } while (receiverId == nodeAgentId);

        int senderId = nodeAgentId;
        // System.out.println(getAID().getLocalName() + " chose receiver NodeAgent" +
        // receiverId);

        List<Integer> shortestPath = findShortestPath1(senderId, receiverId);
        // System.out.println("NODE AGENT PATH: " + shortestPath);
        if (shortestPath != null) {
            propagateMessage(shortestPath, "Hello from NodeAgent" + senderId + " to NodeAgent" + receiverId);
        } else {
            System.out.println("No path found from NodeAgent" + senderId + " to NodeAgent" + receiverId);
        }
    }

    // Helper function to build adjacency list from edgeList
    private Map<Integer, List<Integer>> buildAdjacencyList() {
        Map<Integer, List<Integer>> adjacencyList = new HashMap<>();
        for (Edge edge : edgeList) {
            adjacencyList.computeIfAbsent(edge.from, k -> new ArrayList<>()).add(edge.to);
            adjacencyList.computeIfAbsent(edge.to, k -> new ArrayList<>()).add(edge.from); // Assuming bidirectional
                                                                                           // edges
        }
        return adjacencyList;
    }

    // Helper function to find the shortest path using BFS
    private List<Integer> findShortestPath(Map<Integer, List<Integer>> adjacencyList, int start, int end) {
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

    // Helper function to reconstruct the path from the parent map
    private List<Integer> reconstructPath(Map<Integer, Integer> parentMap, int start, int end) {
        List<Integer> path = new LinkedList<>();
        for (Integer at = end; at != null; at = parentMap.get(at)) {
            path.add(at);
        }
        Collections.reverse(path);
        return path;
    }

    // Function to construct multicast path
    private void processMulticastMessage(String groupName) {
        // Build adjacency list from edgeList
        Map<Integer, List<Integer>> adjacencyList = buildAdjacencyList();

        // Set the current NodeAgent as the source
        int sourceNode = nodeAgentId; // Use nodeAgentId to get the source node ID

        // Retrieve multicast group members and convert them to integer IDs
        List<AID> multicastAIDs = getMulticastGroupMembers(groupName); // Pass the group name to get members
        List<Integer> multicastNodes = multicastAIDs.stream()
                .map(aid -> {
                    try {
                        // Extract numeric part from AID local name
                        String localName = aid.getLocalName();
                        String numericPart = localName.replaceAll("\\D+", ""); // Remove non-digit characters
                        return Integer.parseInt(numericPart); // Convert the numeric part to an integer ID
                    } catch (NumberFormatException e) {
                        System.out.println("Invalid Node ID in multicast group: " + aid.getLocalName());
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        if (multicastNodes.isEmpty()) {
            System.out.println("No multicast nodes available.");
            return;
        }

        // Convert List<Integer> to Set<Integer>
        Set<Integer> multicastNodesSet = new HashSet<>(multicastNodes);

        // Find shortest paths from the source to each multicast node
        Map<Integer, List<Integer>> paths = new HashMap<>();
        for (int node : multicastNodes) {
            List<Integer> path = findShortestPath(adjacencyList, sourceNode, node);
            if (path != null) {
                paths.put(node, path);
            } else {
                System.out.println("No path found from " + sourceNode + " to " + node);
            }
        }

        // Construct multicast path by collecting all unique edges
        Set<int[]> allEdges = new HashSet<>();
        for (List<Integer> path : paths.values()) {
            for (int i = 0; i < path.size() - 1; i++) {
                allEdges.add(new int[] { path.get(i), path.get(i + 1) });
            }
        }

        // Print results and get node-specific data
        printMulticastPath(sourceNode, multicastNodes, paths);
        Map<Integer, Set<Integer>> nodeSpecificData = printNodeSpecificData(paths);

        // Send "Hello" messages with node-specific data to each node
        sendMessagesToNodes(nodeSpecificData, sourceNode, multicastNodesSet);
    }

    private void sendMessagesToNodes(Map<Integer, Set<Integer>> nodeSpecificData, int nodeAgentId,
            Set<Integer> multicastGroup) {
        // Check if the current node is in the nodeSpecificData
        if (!nodeSpecificData.containsKey(nodeAgentId)) {
            System.out.println("No node-specific data for current node ID " + nodeAgentId);
            return;
        }

        // Get the neighbors for the current node
        Set<Integer> multicastNeighbors = nodeSpecificData.get(nodeAgentId);

        // Create a copy of the node-specific data to update the path
        Map<Integer, Set<Integer>> updatedNodeSpecificData = new HashMap<>(nodeSpecificData);

        // Remove the current node's neighbors list from the updated path
        updatedNodeSpecificData.remove(nodeAgentId);

        // Construct the receiver nodes string for the multicast group
        String goal = multicastGroup.toString();

        for (int toNode : multicastNeighbors) {
            // Construct the message content with the required format
            String messageContent = "IPMSG:Hello from node " + nodeAgentId + ";GOAL: " + goal + ";PATH: "
                    + updatedNodeSpecificData.toString();

            // Create and send the ACL message
            ACLMessage message = new ACLMessage(ACLMessage.PROPAGATE);
            message.setContent(messageContent);
            message.addReceiver(new AID("NodeAgent" + toNode, AID.ISLOCALNAME));
            send(message);

            System.out.println("Sent message to NodeAgent" + toNode + ": " + messageContent);
        }
    }

    private void printMulticastPath(int sourceNode, List<Integer> multicastNodes, Map<Integer, List<Integer>> paths) {
        System.out.println("\nSource Node: " + sourceNode);
        System.out.println("Multicast Nodes: " + multicastNodes);

        System.out.println("Multicast Paths:");
        for (Map.Entry<Integer, List<Integer>> entry : paths.entrySet()) {
            int targetNode = entry.getKey();
            List<Integer> path = entry.getValue();
            System.out.println("Path to node " + targetNode + ": " + path.stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining(" -> ")));
        }
    }

    private Map<Integer, Set<Integer>> printNodeSpecificData(Map<Integer, List<Integer>> paths) {
        Map<Integer, Set<Integer>> nodeSpecificData = new HashMap<>();
        for (List<Integer> path : paths.values()) {
            for (int i = 0; i < path.size() - 1; i++) {
                nodeSpecificData.computeIfAbsent(path.get(i), k -> new HashSet<>()).add(path.get(i + 1));
            }
        }

        // Print node-specific data
        System.out.println("Node-specific Data (Message):");
        System.out.println(nodeSpecificData + "\n");

        return nodeSpecificData;
    }

    private List<Integer> findShortestPath1(int start, int end) {
        // Build adjacency list using edgeList
        Map<Integer, List<Integer>> adjacencyList = new HashMap<>();
        for (Edge edge : edgeList) {
            adjacencyList.computeIfAbsent(edge.from, k -> new ArrayList<>()).add(edge.to);
            adjacencyList.computeIfAbsent(edge.to, k -> new ArrayList<>()).add(edge.from); // Assuming bidirectional
                                                                                           // edges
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
                return reconstructPath1(parentMap, start, end);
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

    private List<Integer> reconstructPath1(Map<Integer, Integer> parentMap, int start, int end) {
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

        if (path.size() == 1) {
            // This means the current agent is the final destination
            // System.out.println(getAID().getLocalName() + " received message: " +
            // messageContent);
            return;
        }

        int nextNode = path.remove(0); // Get and remove the first node in the path

        ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
        AID recNode = new AID("NodeAgent" + nextNode, AID.ISLOCALNAME);
        msg.addReceiver(recNode);
        msg.setContent("MSG:" + messageContent + ";PATH:" + path.toString());
        send(msg);
        // System.out.println(getAID().getLocalName() + " forwards message to NodeAgent"
        // + nextNode);
    }

    private void handleGraphMessage(String content) {
        // Split the content into its different parts
        String[] parts = content.split(";");

        // Extract and parse the graph details
        String graphContent = parts[0].substring("GRAPH:".length());
        parseGraphDetails(graphContent);

        // Extract and parse the bus details
        String busDetailsPart = parts[1].substring("BUS_DETAILS:".length());
        System.out.println("DEBUG: " + busDetailsPart);
        parseBusDetails(busDetailsPart);

        // Extract and store the Transformer Multicast group name
        transformerMulticast = parts[2].substring("TRANSFORMER_MULTICAST:".length());

        // Output for debugging
        System.out.println(getAID().getName() + " received graph details and found neighbors: " + neighbors);
        System.out.println(getAID().getName() + " received bus details: " + busDetailsPart);
        System.out.println(getAID().getName() + " received Transformer Multicast Group: " + transformerMulticast);
    }

    private void parseBusDetails(String busContent) {
        // Initialize map to store bus details
        Map<String, String> busDetailsMap = new HashMap<>();

        // Split the bus details based on "Bus "
        String[] busEntries = busContent.split("Bus ");

        for (String entry : busEntries) {
            if (entry.startsWith(getLocalName().replace("NodeAgent", "Bus"))) {
                // Extract details for this specific bus
                String busDetails = "Bus " + entry.trim();
                System.out.println("DEBUG: Extracted details for bus: " + busDetails);

                // Parse the details for the bus
                String[] details = busDetails.split("Details:");
                if (details.length > 1) {
                    String detailsContent = details[1].trim();

                    // Extract connected buses, lines, sources, and loads
                    String connectedBuses = extractDetails(detailsContent, "Connected Buses");
                    String lines = extractDetails(detailsContent, "Lines");
                    String sources = extractDetails(detailsContent, "Sources");
                    String loads = extractDetails(detailsContent, "Loads");

                    // Store the extracted details in organized variables
                    busDetailsMap.put("ConnectedBuses", connectedBuses);
                    busDetailsMap.put("Lines", lines);
                    busDetailsMap.put("Sources", sources);
                    busDetailsMap.put("Loads", loads);

                    // Output for debugging
                    System.out.println(getAID().getName() + " details for bus: " + getLocalName());
                    System.out.println("Connected Buses: " + connectedBuses);
                    System.out.println("Lines: " + lines);
                    System.out.println("Sources: " + sources);
                    System.out.println("Loads: " + loads);
                }
                break;
            }
        }
    }

    // Helper method to extract specific details from the content
    private String extractDetails(String content, String detailType) {
        String searchPattern = "[" + detailType + ":";
        int startIndex = content.indexOf(searchPattern);
        if (startIndex != -1) {
            startIndex += searchPattern.length();
            int endIndex = content.indexOf("]", startIndex);
            if (endIndex != -1) {
                return content.substring(startIndex, endIndex).trim();
            }
        }
        return "";
    }

    private void parseGraphDetails(String graphContent) {
        String[] edges = graphContent.split(",");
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

    private void handleSubAgentCoordinatesMessage(String content) {
        String[] parts = content.substring("SUB:".length()).split(",");
        String subAgentName = parts[0];
        double subX = Double.parseDouble(parts[1]);
        double subY = Double.parseDouble(parts[2]);
        System.out.println(subAgentName + " is active at: (" + subX + ", " + subY + ")");
    }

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
        // System.out.println("Node Agent " + getAID().getName() + " is shutting
        // down.");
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
