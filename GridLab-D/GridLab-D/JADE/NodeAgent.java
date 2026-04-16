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
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NodeAgent extends Agent {

    private double x, y;
    private List<Integer> neighbors = new ArrayList<>();
    private Set<String> receivedMessages = new HashSet<>();
    private List<Coordinate> subAgentCoordinates = new ArrayList<>();
    private WebSocketJavaClient webSocketClient;
    private int busId;

    protected void setup() {
        Object[] args = getArguments();
        if (args != null && args.length > 0) {
            busId = (int) args[0]; // Pass busId as an argument
        } else {
            // Define the regular expression pattern to match "NodeAgent" followed by a
            // number
            Pattern pattern = Pattern.compile("NodeAgent(\\d+)");
            Matcher matcher = pattern.matcher(getAID().getName());
            if (matcher.find()) {
                // Extract the number part
                busId = Integer.parseInt(matcher.group(1));
            } else {
                System.out.println("NodeAgent ID not found.");
            }
        }

        x = Math.random() * 10;
        y = Math.random() * 10;

        System.out.println(getAID().getName() + " is ready at (" + x + ", " + y + ") with BusId:" + busId + " .");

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
            webSocketClient = new WebSocketJavaClient(new URI("ws://172.16.9.247:8765"), busId, this);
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
                    if (content.startsWith("NEIGHBOURS:")) {
                        handleNeighborsMessage(content);
                    } else if (content.startsWith("SUB:")) {
                        handleSubAgentCoordinatesMessage(content);
                    }
                    // else if (content.startsWith("DATA:")) {
                    // handleDataMessage(content);
                    // }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE) {
                    if (!receivedMessages.contains(messageID)) {
                        receivedMessages.add(messageID);
                        System.out.println(
                                getAID().getLocalName() + " received message from " + senderName + ": " + content);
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

    private void handleNeighborsMessage(String content) {
        String neighborsContent = content.substring("NEIGHBOURS:".length());
        neighbors = parseNeighbors(neighborsContent);
        System.out.println(getAID().getName() + " received neighbors: " + neighbors);
    }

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

    private List<Integer> parseNeighbors(String content) {
        List<Integer> neighborList = new ArrayList<>();
        try {
            content = content.trim();
            if (!content.isEmpty()) {
                String[] parts = content.split(",");
                for (String part : parts) {
                    String neighborStr = part.replaceAll("\\D+", "");
                    if (!neighborStr.isEmpty()) {
                        int neighbor = Integer.parseInt(neighborStr);
                        neighborList.add(neighbor);
                    }
                }
            }
        } catch (NumberFormatException e) {
            System.err.println("Error parsing neighbors: " + e.getMessage());
        }
        return neighborList;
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
