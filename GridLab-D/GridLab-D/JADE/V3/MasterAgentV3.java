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
import jade.core.behaviours.OneShotBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.core.behaviours.WakerBehaviour;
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
import java.util.stream.Collectors;
import java.io.BufferedReader;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.io.IOException;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONObject;
import javafx.util.Pair;

import java.net.URI;
import java.net.URISyntaxException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.text.SimpleDateFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public class MasterAgent extends Agent {

    private Map<String, Coordinate> nodeCoordinates = new HashMap<>();
    private Map<String, List<Coordinate>> subAgentCoordinates = new HashMap<>();
    private Set<String> receivedMessages = new HashSet<>();
    private List<Edge> finalEdges = new ArrayList<>();
    protected mxGraph graph;
    private Object parent;
    private WebSocketJavaClient webSocketClient;
    private Map<String, Boolean> nodeStatus = new HashMap<>();
    private mxGraphComponent graphComponent;
    private Map<String, Object> vertexObjects = new HashMap<>();
    protected Map<String, Object> containerObjects = new HashMap<>();
    private String dssFilePath = "C:/Users/FORSH/Desktop/OpenDSS/Project/new.dss";
    private static Map<String, BusDetails> busConnections = new HashMap<>();
    private String transformerGroupName = "None";  // Initialize with "None"
    private Map<String, Integer> seq_num = new HashMap<>();
    private List<Integer> masterAgentNeighbors = new ArrayList<>();
    private int num_agents = 2;
    private int MasterAgentID = num_agents + 1;
    
    private PublicKey publicKey;
    private PrivateKey privateKey;
    private Map<String, SecretKey> symmetricKeys = new HashMap<>();
    private Map<String, String> hmacKeys = new HashMap<>();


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
//        addBehaviour(new jade.core.behaviours.WakerBehaviour(this, 3000) {
//            protected void onWake() {
//                randomlyChooseSenderNode();
////                System.out.println("MASTER AGENT: " + nodeStatus);
////                checkNodeColor("NodeAgent1");
//            }
//        });
//        
//        addBehaviour(new jade.core.behaviours.WakerBehaviour(this, 1000) {
//            protected void onWake() {
//                randomlyCreateMulticastGroup();
//            }
//        });
        
     // Call initWebSocketClient after printing keys
        addBehaviour(new WakerBehaviour(this, 3000) {
            @Override
            protected void onWake() {
            	initWebSocketClient();
            }
        });
        addBehaviour(new WakerBehaviour(this, 5000) {
            @Override
            protected void onWake() {
                generateAsymmetricKeyPair();
                addBehaviour(new SendPublicKeyBehaviour()); // Call SendPublicKeyBehaviour after generating the key pair
            }
        });
        
        addBehaviour(new PrintSymmetricAndHMACKeys(this, 9000));
        addBehaviour(new MasterSendMessageBehaviour(this, 10000));
    }
    
 // Behavior to print all stored Symmetric and HMAC Keys after a 5-second delay
    private class PrintSymmetricAndHMACKeys extends WakerBehaviour {
        public PrintSymmetricAndHMACKeys(Agent a, long timeout) {
            super(a, timeout);
        }

        @Override
        protected void onWake() {
            // Print stored Symmetric Keys
            System.out.println(getLocalName() + ": Symmetric Keys:");
            for (Map.Entry<String, SecretKey> entry : symmetricKeys.entrySet()) {
                String nodeAgentID = entry.getKey();
                SecretKey key = entry.getValue();
                String encodedKey = Base64.getEncoder().encodeToString(key.getEncoded());
                System.out.println("SK  NodeAgent: " + nodeAgentID + " -> Symmetric Key: " + encodedKey);
            }
            System.out.println("Total Symmetric Keys stored: " + symmetricKeys.size());

            // Print stored HMAC Keys
            System.out.println(getLocalName() + ": HMAC Keys:");
            for (Map.Entry<String, String> entry : hmacKeys.entrySet()) {
                String nodeAgentID = entry.getKey();
                String key = entry.getValue();
                System.out.println("HK  NodeAgent: " + nodeAgentID + " -> HMAC Key: " + key);
            }
            System.out.println("Total HMAC Keys stored: " + hmacKeys.size());

        }
    }
    
    private void initWebSocketClient() {
        try {
            // Pass the nodeAgent instance to WebSocketJavaClient
            webSocketClient = new WebSocketJavaClient(new URI("ws://192.168.1.11:8765"), MasterAgentID, this);
            webSocketClient.connect();
        } catch (URISyntaxException e) {
            e.printStackTrace();
        }
    }
    
    private class MasterSendMessageBehaviour extends TickerBehaviour {

        public MasterSendMessageBehaviour(Agent a, long period) {
            super(a, period);
        }

        @Override
        protected void onTick() {
            try {
                // Prepare the request JSON object
                JSONObject request = new JSONObject();
                request.put("requestType", "Value"); // Request type for the MasterAgent
                request.put("Source", "MasterAgent"); // Source as MasterAgent

                // Send the request to the WebSocket server
                webSocketClient.send(request.toString());

                // Output for debugging
                System.out.println("MasterAgent request sent: " + request.toString());

            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    
 // Method to set HMAC key for a specific nodeAgentID
    protected void setHMACKey(String nodeAgentID, String hmacKey) {
        hmacKeys.put(nodeAgentID, hmacKey);
        System.out.println(getLocalName() + ": HMAC Key set for " + nodeAgentID);
    }

    // Method to set Symmetric key for a specific nodeAgentID
    protected void setSymmetricKey(String nodeAgentID, SecretKey symmetricKey) {
        symmetricKeys.put(nodeAgentID, symmetricKey);
        System.out.println(getLocalName() + ": Symmetric Key set for " + nodeAgentID);
    }

    // Method to get HMAC key for a specific nodeAgentID
    protected String getHMACKey(String nodeAgentID) {
        return hmacKeys.get(nodeAgentID);
    }

    // Method to get Symmetric key for a specific nodeAgentID
    protected SecretKey getSymmetricKey(String nodeAgentID) {
        return symmetricKeys.get(nodeAgentID);
    }
    
    private SecretKey generateSymmetricKey() {
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("AES");
            keyGen.init(128);
            return keyGen.generateKey();
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
    
    private String encryptSymmetricKey(PublicKey publicKey, String messageContent) {
        try {
            // Initialize RSA cipher for encryption
            Cipher cipher = Cipher.getInstance("RSA");
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            
            // Encrypt the message content
            byte[] encryptedContent = cipher.doFinal(messageContent.getBytes());
            
            // Encode the encrypted content to Base64 to return as a string
            return Base64.getEncoder().encodeToString(encryptedContent);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
    
    private String generateHMACKey() {
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("HmacSHA256");
            keyGen.init(256); // HMAC key size
            SecretKey secretKey = keyGen.generateKey();
            return Base64.getEncoder().encodeToString(secretKey.getEncoded());
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
    
    private Map<String, String> decryptSymmetricKey(PrivateKey privateKey, String encryptedMessage) {
        try {
        	System.out.println("DEC 1(" + getLocalName() + "): " + encryptedMessage);
            Cipher cipher = Cipher.getInstance("RSA");
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] decodedMessage = Base64.getDecoder().decode(encryptedMessage);
            byte[] decryptedBytes = cipher.doFinal(decodedMessage);
            String decryptedContent = new String(decryptedBytes);
            System.out.println("DEC 2(" + getLocalName() + "): " + decryptedContent);
            // Split the decrypted content into its components
            Map<String, String> keyMap = new HashMap<>();
            keyMap.put("SYMMETRIC KEY", decryptedContent.substring(decryptedContent.indexOf("SYMMETRIC KEY: ") + "SYMMETRIC KEY: ".length(), decryptedContent.indexOf("; HMAC KEY:")).trim());
            keyMap.put("HMAC KEY", decryptedContent.substring(decryptedContent.indexOf("; HMAC KEY: ") + "; HMAC KEY: ".length(), decryptedContent.indexOf("; TIME:")).trim());
            keyMap.put("TIME", decryptedContent.substring(decryptedContent.indexOf("; TIME: ") + "; TIME: ".length()).trim());

            return keyMap;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
    
    private String decryptMessage(String message, String senderLocalName) {
        try {
            // Extract the encrypted message and received HMAC value
            String[] parts = message.split("; HMAC:");
            if (parts.length != 2) {
                throw new IllegalArgumentException("Invalid message format. Expected '; HMAC KEY:'");
            }

            String encryptedData = parts[0];
            String receivedHMAC = parts[1];

            // Retrieve the HMAC key for the sender
            String hmacKey = hmacKeys.get(senderLocalName);
            if (hmacKey == null) {
                throw new IllegalArgumentException("No HMAC key found for sender: " + senderLocalName);
            }

            // Verify the HMAC
            String calculatedHMAC = generateHMAC(encryptedData, hmacKey);
            if (!calculatedHMAC.equals(receivedHMAC)) {
                System.out.println("HMAC verification failed. Data integrity compromised.");
                return null;
            }
            System.out.println("HMAC Verification Passed.");

            // Retrieve the symmetric key for the sender
            SecretKey symmetricKey = symmetricKeys.get(senderLocalName);
            if (symmetricKey == null) {
                throw new IllegalArgumentException("No symmetric key found for sender: " + senderLocalName);
            }

            // Initialize the cipher for decryption
            Cipher cipher = Cipher.getInstance("AES");
            cipher.init(Cipher.DECRYPT_MODE, symmetricKey);

            // Decode the Base64 encoded encrypted message
            byte[] decodedBytes = Base64.getDecoder().decode(encryptedData);

            // Perform decryption
            byte[] decryptedBytes = cipher.doFinal(decodedBytes);

            // Convert decrypted bytes to string and return
            String decryptedData = new String(decryptedBytes);

            // Check data quality
            String[] dataParts = decryptedData.split(", ");
            boolean dataQuality = false;

            for (String part : dataParts) {
                if (part.startsWith("Data Quality: ")) {
                    dataQuality = Boolean.parseBoolean(part.substring("Data Quality: ".length()));
                    break;
                }
            }

            if (!dataQuality) {
                System.out.println("WARNING: Data quality is false. Possible data integrity issues.");
            }

            return decryptedData;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }
    
    private String generateHMAC(String data, String key) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKeySpec = new SecretKeySpec(key.getBytes(), "HmacSHA256");
        mac.init(secretKeySpec);
        byte[] hmacBytes = mac.doFinal(data.getBytes());
        return Base64.getEncoder().encodeToString(hmacBytes);
    }
    
 // Method to generate asymmetric key pair
    private void generateAsymmetricKeyPair() {
        try {
            KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
            keyGen.initialize(2048);
            KeyPair keyPair = keyGen.generateKeyPair();
            publicKey = keyPair.getPublic();
            privateKey = keyPair.getPrivate();
            System.out.println(getLocalName() + ": Asymmetric Key Generated");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

 // Behavior for the receiver to send its public key
    private class SendPublicKeyBehaviour extends OneShotBehaviour {
        @Override
        public void action() {
            // Get the public key and current timestamp
            String publicKeyString = Base64.getEncoder().encodeToString(publicKey.getEncoded());
            String timestamp = getCurrentTimestamp(); // Get the current timestamp in the required format
            
            // Construct the message content to be hashed
            String contentToHash = "PUBLIC KEY: " + publicKeyString + "; TIME: " + timestamp;
            System.out.println("SEND 1: " + contentToHash);
            // Generate the hash for the entire content including the timestamp
            String hashValue = generateHash(contentToHash); // Generate hash using a common algorithm
            System.out.println("SEND 2: " + hashValue);
            // Construct the final ACL message content with the public key, timestamp, and hash
            String messageContent = "BROADCAST: " + contentToHash + "; HMAC: " + hashValue;

            // Send the ACL message
            ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
            msg.addReceiver(getAID(getLocalName())); // Send to itself
            msg.setContent(messageContent); // Set the content to the constructed message
            send(msg);
            System.out.println(getLocalName() + ": Public Key Sent with Timestamp and HMAC");

            // Prepare WebSocket message content
            String webSocketMessageContent = "BROADCAST: PUBLIC KEY: " + publicKeyString;

            // Use the communicateToWebsocket function to send the WebSocket communication request
            communicateToWebsocket(getLocalName(), "ENCRYPTION", webSocketMessageContent, getLocalName(), timestamp, "Communication");
        }
    }

    
    private String generateHash(String message) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(message.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
            return "";
        }
    }

    private String getCurrentTimestamp() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
        return sdf.format(new Date());
    }
    
 // Common function to update sequence number and send WebSocket request
//    private void sendCommunicationRequest(String receiverNodeAgent, String message) {
//        try {
//            // Update sequence number for the receiver node agent
//            int sequenceNumber = seq_num.getOrDefault(receiverNodeAgent, 0);
//            seq_num.put(receiverNodeAgent, sequenceNumber + 1);
//
//            // Generate HMAC for the message
//         // Get the HMAC key for the receiver node agent
//            String hmacKey = hmacKeys.get(receiverNodeAgent);
//            String messageHash = generateHMAC(message, hmacKey);
//
//            // Format the WebSocket request
//            String requestTimestamp = getCurrentTimestamp();
//            JSONObject request = new JSONObject();
//            request.put("requestType", "Communication");
//            request.put("receiver_bus_id", receiverNodeAgent);
//            request.put("sequence_number", sequenceNumber);
//            request.put("message", message);
//            request.put("message_hash", messageHash);
//            request.put("timestamp", requestTimestamp);
//
//            // Send the request
//            webSocketClient.send(request.toString());
//
//            // Output for debugging
//            System.out.println("WEBSOCKET: " + request.toString());
//
//        } catch (Exception e) {
//            e.printStackTrace();
//        }
//    }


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
//                System.out.println("Current color of " + nodeName + ": " + color);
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
//                    System.out.println("Changed color of " + nodeName + " to " + colorHex);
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
                nodeStyle.put(mxConstants.STYLE_WHITE_SPACE, "wrap"); // Enable text wrapping
                graph.getStylesheet().putCellStyle("nodeStyle", nodeStyle);

                // Style for container box
                Map<String, Object> containerStyle = new HashMap<>();
                containerStyle.put(mxConstants.STYLE_SHAPE, mxConstants.SHAPE_RECTANGLE);
                containerStyle.put(mxConstants.STYLE_FILLCOLOR, "#d3d3d3"); // Light gray fill color
                containerStyle.put(mxConstants.STYLE_STROKECOLOR, "#000000");
                containerStyle.put(mxConstants.STYLE_OPACITY, 80); // Adjust opacity if needed
                containerStyle.put(mxConstants.STYLE_MOVABLE, false); // Ensure container box is not movable
                containerStyle.put(mxConstants.STYLE_RESIZABLE, false); // Ensure container box is not resizable
                containerStyle.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_TOP); // Align vertically to the top
                containerStyle.put(mxConstants.STYLE_ALIGN, mxConstants.ALIGN_LEFT); // Align horizontally to left
                containerStyle.put(mxConstants.STYLE_ROUNDED, true); // Round the corners of the container
                containerStyle.put(mxConstants.STYLE_ARCSIZE, 10); // Adjust corner roundness as needed
                containerStyle.put(mxConstants.STYLE_SHADOW, true); // Add shadow for visual effect
                containerStyle.put(mxConstants.STYLE_GLASS, true); // Make it look like glass
                containerStyle.put(mxConstants.STYLE_WHITE_SPACE, "wrap"); // Enable wrapping for the container as well
                graph.getStylesheet().putCellStyle("containerStyle", containerStyle);

                // Fixed factor for positioning
                double xfactor = 4.0;
                double yfactor = 5.0;

                // Draw NodeAgents and connect edges
                for (Map.Entry<String, Coordinate> entry : nodeCoordinates.entrySet()) {
                    String nodeAgentName = entry.getKey();
                    Coordinate nodeCoord = entry.getValue();

                    // Calculate static positions based on coordinates multiplied by factor
                    double nodeX = nodeCoord.x * xfactor; 
                    double nodeY = nodeCoord.y * yfactor; 

                    double nodeWidth = 30 * xfactor;
                    double nodeHeight = 17 * yfactor;

                    // Insert NodeAgent vertex
                    Object nodeVertex = graph.insertVertex(parent, null, nodeAgentName, nodeX, nodeY, nodeWidth, nodeHeight, "nodeStyle");
                    vertexObjects.put(nodeAgentName, nodeVertex);

                    // Calculate container box position centered on NodeAgent
                    double containerWidth = nodeWidth + 100; // Width of the container box
                    double containerHeight = nodeHeight + 100; // Height of the container box
                    double containerX = 0; // Center horizontally
                    double containerY = 17; // Adjust vertically as needed

                    // Create scrollable content as plain text (since HTML is not rendered as expected)
                    String longText = "This is a long text inside the container box for nodeAgent " + nodeAgentName +
                                      ". Add your content here. Scroll to see more text... Repeat this text to simulate " +
                                      "long content. Lorem ipsum dolor sit amet, consectetur adipiscing elit. Integer " +
                                      "nec odio. Praesent libero. Sed cursus ante dapibus diam. Sed nisi.";

                    // Insert container vertex with scrollable content (adjusted with wrapping)
                    Object containerVertex = graph.insertVertex(nodeVertex, null, longText, containerX, containerY,
                                                                containerWidth, containerHeight, "containerStyle");
                    containerObjects.put(nodeAgentName + "_container", containerVertex);

                    // Draw sub-agents near the NodeAgent with offset
                    List<Coordinate> subAgentCoords = generateSubAgentCoordinates(nodeCoord); 
                    for (int i = 0; i < subAgentCoords.size(); i++) {
                        Coordinate subCoord = subAgentCoords.get(i);
                        double subX = subCoord.x * xfactor;
                        double subY = subCoord.y * yfactor;
                        String subAgentName = "SubAgent" + nodeAgentName + "_" + i;
                        Object subVertex = graph.insertVertex(parent, null, subAgentName, subX, subY, 40, 40, mxConstants.SHAPE_ELLIPSE);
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
                    if (edge.from == num_agents) {
                        graph.insertEdge(parent, null, "", vertexObjects.get("MasterAgent"), vertexObjects.get(toNode));
                    }

                    // Connect NodeAgent to MasterAgent
                    if (edge.to == num_agents) {
                        graph.insertEdge(parent, null, "", vertexObjects.get(fromNode), vertexObjects.get("MasterAgent"));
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
                String content = msg.getContent();
                String messageID = senderName + content;

                if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("COORD")) {
                    // Extract and process both node agent and subagent coordinates
                    String[] parts = msg.getContent().split(";");

                    for (String part : parts) {
                        if (part.startsWith("COORD")) {
                            // Handle coordinate message from NodeAgent
                            String[] MSGcontent = part.substring("COORD".length()).split(",");
                            double x = Double.parseDouble(MSGcontent[1]);
                            double y = Double.parseDouble(MSGcontent[2]);
                            nodeCoordinates.put(senderName, new Coordinate(x, y));
//                            System.out.println(
//                                    "MasterAgent received coordinates from " + senderName + ": (" + x + ", " + y + ")");
                        } else if (part.startsWith("SUBCOORD")) {
                            // Handle coordinate message from SubAgent
                            String[] MSGcontent = part.substring("SUBCOORD".length()).split(",");
                            String subAgentName = MSGcontent[0];
                            double x = Double.parseDouble(MSGcontent[1]);
                            double y = Double.parseDouble(MSGcontent[2]);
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
                    //visualizeGraph();

                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("MSG:")) {
                    // Extract message content and path
                    int pathIndex = content.indexOf(";PATH:");
                    if (pathIndex != -1) {
                        // Extract the encrypted and HMAC message content
                        String encryptedAndHMACMessage = content.substring("MSG:".length(), pathIndex).trim();

                        // Extract path string
                        String pathStr = content.substring(pathIndex + ";PATH:".length()).trim();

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

                        // Extract the encrypted data and HMAC value
                        int hmacIndex = encryptedAndHMACMessage.indexOf("; HMAC:");
                        if (hmacIndex != -1) {
//                            // Extract the encrypted data
//                            String encryptedData = encryptedAndHMACMessage.substring("DataMSG:".length(), hmacIndex).trim();
//
//                            // Extract the HMAC value
//                            String receivedHMAC = encryptedAndHMACMessage.substring(hmacIndex + ";HMAC:".length()).trim();

                            // Call decryptMessage to handle HMAC verification, decryption, and data quality checks
                            String decryptedData = decryptMessage(encryptedAndHMACMessage, senderName);
                            if (decryptedData == null) {
                                System.out.println("Decryption failed or HMAC verification failed.");
                                return;
                            }

                            System.out.println(getLocalName() + "(UNICAST): Received Data from " + senderName + " -> " + decryptedData);

                            // Continue processing with decrypted data, like handling DataMSG
                            if (decryptedData.startsWith("DataMSG:")) {
                                handleDataMessage(decryptedData.substring("DataMSG:".length()).trim(), path, senderName);
                            } else {
                                // Handle other types of messages if needed
                            }
                        } else {
                            // Handle error if ";HMAC:" is not found
                            System.out.println("Invalid message format. Missing ';HMAC:'");
                        }
                    } else {
                        // Handle error if ";PATH:" is not found
                        System.out.println("Invalid message format. Missing ';PATH:'");
                    }
                }else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("BROADCAST:")) {
                    if (!receivedMessages.contains(messageID)) {
                        receivedMessages.add(messageID);
                        
                        // Extract the content without the "BROADCAST:" prefix
                        String splicedContent = content.substring("BROADCAST:".length()).trim();
                        
                        // Extract the received hash value from the message
                        String receivedHash = content.substring(content.lastIndexOf("; HMAC:") + 8).trim();
                        String contentToValidate = splicedContent.substring(0, splicedContent.lastIndexOf("; HMAC:")).trim(); // Extract content part excluding the hash
                        String recalculatedHash = generateHash(contentToValidate);
                        
                     // Extract the content part excluding the hash and timestamp
                        String contentToWebsocket = splicedContent.substring(0, splicedContent.lastIndexOf("; TIME:")).trim();
                        
                        if (receivedHash.equals(recalculatedHash)) {
                        	
                        	int sequenceNumber = seq_num.getOrDefault(senderName, 0);
                			seq_num.put(senderName, sequenceNumber - 1);
                			System.out.println("SEQ4(" + getLocalName() + "): " + seq_num);
                        	               			
                            // Extract the timestamp from the content
                            String extractedTimestamp = contentToValidate.substring(contentToValidate.lastIndexOf("; TIME:") + 7).trim();
                            
                            // Send acknowledgment using the communicateToWebsocket function
                            try {
                                
                            	// Call the communicateToWebsocket function
                                communicateToWebsocket(
                                    senderName,              // receiver_bus_id
                                    "ENCRYPTION",             // message_type
                                    contentToWebsocket,          // message
                                    getLocalName(), 
                                    extractedTimestamp,      // timestamp (parsed from content)
                                    "Acknowledgement"             // requestType
                                    
                                 );
                                System.out.println("ACK: BROADCAST " + getLocalName() + splicedContent);

                            } catch (Exception e) {
                                e.printStackTrace();
                            }

                            // Create a new ACLMessage with the spliced content
                            ACLMessage splicedMsg = msg.createReply();
                            splicedMsg.setPerformative(ACLMessage.PROPAGATE);
                            splicedMsg.setContent(splicedContent);
                            System.out.println("BROADCAST: " + splicedMsg);

                            // Forward the spliced message to neighbors
                            forwardMessageToNeighbors(splicedMsg);

                           
                        } else {
                            System.out.println("ERROR: Data corrupted. Received hash does not match recalculated hash.");
                        }
                    } else {
                        // Optionally log or handle duplicate message
                        // System.out.println(getAID().getLocalName() + " already received this message, not forwarding.");
                    }
                }else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("PUBLIC KEY: ")) {
                    try {
                    	System.out.println("PUBLIC 1(" + getLocalName() + "): " + msg.getContent());
                    	// Extract the public key, timestamp, and HMAC from the message
                        String publicKeyContent = content.substring("PUBLIC KEY: ".length(), content.indexOf("; TIME:")).trim();
                        System.out.println("PUBLIC 2(" + getLocalName() + "): " + publicKeyContent);
                        String timestamp = content.substring(content.indexOf("; TIME:") + "; TIME:".length(), content.indexOf("; HMAC:")).trim();
                        System.out.println("PUBLIC 3(" + getLocalName() + "): " + timestamp);
                        String receivedHash = content.substring(content.indexOf("; HMAC:") + "; HMAC:".length()).trim();
                        System.out.println("PUBLIC 4(" + getLocalName() + "): " + receivedHash);

                        // Prepare the content for hash validation using PUBLIC KEY and TIME
                        String contentToValidate = "PUBLIC KEY: " + publicKeyContent + "; TIME: " + timestamp;
                        System.out.println("PUBLIC 5(" + getLocalName() + "): " + contentToValidate);
                        String recalculatedHash = generateHash(contentToValidate);
                        System.out.println("PUBLIC 6(" + getLocalName() + "): " + recalculatedHash);
                        
                        String contentToWebsocket = content.substring(0, content.indexOf("; TIME:") + "; TIME:".length()).trim();

                        // Validate the hash
                        if (receivedHash.equals(recalculatedHash)) {
                            System.out.println(getLocalName() + ": Hash validated successfully.");
                            
                         // Call communicateToWebsocket() with the parameters
                            communicateToWebsocket(
                                senderName,                  // receiver_bus_id
                                "ENCRYPTION",               // messageType
                                contentToWebsocket,           // message (use the content of the received message excluding HMAC and TIME)
                                getLocalName(),             // source
                                timestamp,                  // timestamp (extracted from the received message)
                                "Acknowledgement"          // requestType
                                
                            );
                            System.out.println("WEB 3: " + getLocalName() + " " + senderName + " " + timestamp);

                            // Decode the public key from the received message
                            byte[] publicKeyBytes = Base64.getDecoder().decode(publicKeyContent);
                            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
                            X509EncodedKeySpec keySpec = new X509EncodedKeySpec(publicKeyBytes);
                            PublicKey receiverPublicKey = keyFactory.generatePublic(keySpec);
                            System.out.println(getLocalName() + " received public key from " + senderName);

                            // Generate Symmetric and HMAC keys for the senderAgent
                            SecretKey symmetricKey = generateSymmetricKey();
                            setSymmetricKey(senderName, symmetricKey);

                            String hmacKey = generateHMACKey();
                            setHMACKey(senderName, hmacKey);

                            // Format the keys into a single message string with timestamp
                            String currentTimestamp = getCurrentTimestamp();
                            String keyMessageWithoutTime = "SYMMETRIC KEY: " + Base64.getEncoder().encodeToString(symmetricKey.getEncoded()) +
                                                "; HMAC KEY: " + hmacKey;
                            
                            String keyMessage = keyMessageWithoutTime + "; TIME: " + currentTimestamp;

                            // Encrypt the keyMessage using the receiver's public key
                            String encryptedMessage = encryptSymmetricKey(receiverPublicKey, keyMessage);

                            // Generate HMAC for the encrypted message
                            String messageToHash = "SYMMETRIC_AND_HMAC_KEYS: " + encryptedMessage;
                            String hmacValue = generateHash(messageToHash);

                            // Format the final message with HMAC
                            String encryptedAndHMACMessage = "SYMMETRIC_AND_HMAC_KEYS: " + encryptedMessage +
                                                             "; HMAC: " + hmacValue;

                            // Send the encrypted keys back to the sender
                            ACLMessage responseMsg = new ACLMessage(ACLMessage.INFORM);
                            responseMsg.addReceiver(msg.getSender());
                            responseMsg.setContent(encryptedAndHMACMessage);
                            send(responseMsg);
                            System.out.println(getLocalName() + " sent encrypted keys to " + senderName + " A: " + responseMsg);
                            
                         // Call communicateToWebsocket() with necessary parameters
                            communicateToWebsocket(
                                senderName,                  // receiver_bus_id
                                "ENCRYPTION",                // messageType
                                messageToHash, // message
                                getLocalName(),              // source
                                currentTimestamp,           // timestamp
                                "Communication"            // requestType
                                
                            );

                        } else {
                            // If the hashes do not match, print an error message
                            System.out.println("ERROR: Data corruption. Hash value mismatch.");
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }else if (msg.getContent().startsWith("SYMMETRIC_AND_HMAC_KEYS: ")) {
                    try {
                        System.out.println("SYM 1(" + getLocalName() + "): " + msg.getContent());
                        
                        // Extract the portion before the "; HMAC:" which contains the encrypted symmetric and HMAC keys
                        String encryptedMessage = msg.getContent().substring("SYMMETRIC_AND_HMAC_KEYS: ".length(), msg.getContent().indexOf("; HMAC:")).trim();
                        System.out.println("SYM 2(" + getLocalName() + "): " + encryptedMessage);

                        // Extract the received HMAC from the message
                        String receivedHMAC = msg.getContent().substring(msg.getContent().indexOf("; HMAC: ") + "; HMAC: ".length()).trim();

                        // Recalculate the HMAC using the received encrypted message
                        String recalculatedHMAC = generateHash("SYMMETRIC_AND_HMAC_KEYS: " + encryptedMessage);

                        // Validate the received HMAC with the recalculated HMAC
                        if (recalculatedHMAC.equals(receivedHMAC)) {
                            System.out.println(getLocalName() + ": HMAC validation successful.");

                            // Decrypt the message to extract the symmetric key, HMAC key, and timestamp
                            Map<String, String> keyMap = decryptSymmetricKey(privateKey, encryptedMessage);

                            if (keyMap != null) {
                                String decryptedSymmetricKey = keyMap.get("SYMMETRIC KEY");
                                String decryptedHMACKey = keyMap.get("HMAC KEY");
                                String timestamp = keyMap.get("TIME");

                                // Convert the decrypted symmetric key to the appropriate format and store it
                                SecretKey finalSymmetricKey = new SecretKeySpec(Base64.getDecoder().decode(decryptedSymmetricKey), "AES");
                                hmacKeys.put(senderName, decryptedHMACKey);

                                // Store the decrypted symmetric key
                                symmetricKeys.put(senderName, finalSymmetricKey);

                                System.out.println(getLocalName() + ": Successfully received and stored keys from " + senderName);
                                System.out.println(getLocalName() + ": SymmetricKeys=" + symmetricKeys);
                                System.out.println(getLocalName() + ": HMACKeys=" + hmacKeys);
                                System.out.println(getLocalName() + ": Received timestamp: " + timestamp);

                                // Prepare the message for WebSocket communication without the "TIME: " and "HMAC:" fields
//                                String messageForWebSocket = encryptedMessage.replaceFirst("; TIME: [^;]*", "").trim();
                                
                                String contentToWebsocket = content.substring(0, content.indexOf("; HMAC:") + "; HMAC:".length()).trim();

                                // Call communicateToWebsocket() to acknowledge the receipt of the symmetric and HMAC keys
                                communicateToWebsocket(senderName, "ENCRYPTION", contentToWebsocket, getLocalName(), timestamp, "Acknowledgement");

                            } else {
                                System.out.println(getLocalName() + ": Error in decrypting the symmetric and HMAC keys.");
                            }
                        } else {
                            System.out.println(getLocalName() + ": HMAC validation failed. Message integrity compromised.");
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        System.out.println(getLocalName() + ": Error in processing received symmetric and HMAC keys.");
                    }
                }else if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("ACK:")) {
                    // Handle acknowledgment messages
                    //System.out.println("Received acknowledgment from " + senderName);
                    updateNodeStatus(senderName, true); // Update node status to green
                }
            } else {
                block();
            }
        }
    }
    
//    private String extractTimestampFromContent(String content) {
//        // Define the prefix to look for in the content
//        String timestampPrefix = "TIME: ";
//
//        // Check if the content contains the timestamp prefix
//        if (content.contains(timestampPrefix)) {
//            // Find the start index of the timestamp
//            int startIndex = content.indexOf(timestampPrefix) + timestampPrefix.length();
//
//            // Find the end index of the timestamp
//            int endIndex = content.indexOf(';', startIndex);
//            if (endIndex == -1) {
//                // If there's no ';', assume the timestamp goes until the end of the string
//                endIndex = content.length();
//            }
//
//            // Extract and return the timestamp substring
//            return content.substring(startIndex, endIndex).trim();
//        } else {
//            // If the timestamp prefix is not found, return an empty string or handle it as needed
//            return "";
//        }
//    }
    
 // Define the communicateToWebsocket function
    private void communicateToWebsocket(String receiverBusId, String messageType, String message, 
            String source, String timestamp, String requestType) {

	    // Increment sequence number 
	    int sequenceNumber = seq_num.getOrDefault(receiverBusId, 0);
	    seq_num.put(receiverBusId, sequenceNumber + 1);
	    System.out.println("SEQ0(" + getLocalName() + "): " + seq_num);
	
	    // Prepare WebSocket request JSON object
	    JSONObject webSocketRequest = new JSONObject();
	    webSocketRequest.put("requestType", requestType);
	    webSocketRequest.put("receiver_bus_id", receiverBusId);
	    webSocketRequest.put("sequence_number", seq_num.getOrDefault(receiverBusId, 0));
	    webSocketRequest.put("message_type", messageType);
	    webSocketRequest.put("message", message);
	    webSocketRequest.put("timestamp", timestamp);
	    webSocketRequest.put("Source", source);
	
	    // Set the acknowledgement parameter if requestType is "Acknowledgement"
	    if ("Acknowledgement".equals(requestType)) {
	        webSocketRequest.put("acknowledgement", getCurrentTimestamp());
	    }
	
	    // Send WebSocket request
	    System.out.println("WEBSOCKET(" + source + "): " + webSocketRequest.toString());
	    webSocketClient.send(webSocketRequest.toString());
	    System.out.println(source + ": WebSocket Request Sent: " + webSocketRequest.toString());
	}


    
    private void handleDataMessage(String content, List<Integer> path, String senderName) {
        if (content.startsWith("Timestamp:")) {
            // Split the content by line breaks for parsing
            String[] lines = content.split("\n");

            String timestamp = null;
            String busId = null;
            StringBuilder busDataBuilder = new StringBuilder();
            StringBuilder connectedObjectsDataBuilder = new StringBuilder();

            boolean processingBusData = false;
            boolean processingConnectedObjectsData = false;

            for (String line : lines) {
                if (line.startsWith("Timestamp:")) {
                    timestamp = line.split(":")[1].trim();
                } else if (line.startsWith("  Bus Data:")) {
                    processingBusData = true;
                    processingConnectedObjectsData = false;
                } else if (line.startsWith("  Connected Objects Data:")) {
                    processingBusData = false;
                    processingConnectedObjectsData = true;
                } else if (processingBusData) {
                    if (line.startsWith("    ID:")) {
                        busId = line.split(":")[1].trim();
                    }
                    busDataBuilder.append(line).append("\n");
                } else if (processingConnectedObjectsData) {
                    connectedObjectsDataBuilder.append(line).append("\n");
                }
            }

            // Ensure both busId and timestamp are valid
            if (busId != null && timestamp != null) {
                // Remove the "T" and replace with space for formatting purposes
                String formattedTimestamp = timestamp.replace("T", " ");

                // Mapping busId to nodeAgentId
                int busIndex = Integer.parseInt(busId.replace("bus", ""));
                String nodeAgentId = "NodeAgent" + busIndex;

                // Format the bus data and connected objects data into an organized text
                String organizedData = busDataBuilder.toString() + connectedObjectsDataBuilder.toString();

                // Update the data within the container of the corresponding nodeAgent
                Object containerVertex = containerObjects.get(nodeAgentId + "_container");
                if (containerVertex != null) {
                    graph.getModel().setValue(containerVertex, organizedData);
                }
            }
        }
    }

    
    private void forwardMessageToNeighbors(ACLMessage receivedMsg) {
        for (int neighbor : masterAgentNeighbors) {
            ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
            System.out.println("FOR 1(" + getLocalName() + "): " + receivedMsg);

            // Update the TIME in the message content and get the updated timestamp
            Map.Entry<String, String> updatedContentAndTimestamp = updateTimestampInMessage(receivedMsg.getContent());
            String updatedContent = updatedContentAndTimestamp.getKey();
            String updatedTimestamp = updatedContentAndTimestamp.getValue();

            msg.setContent(updatedContent);
            System.out.println("FOR 2(" + getLocalName() + "): " + updatedContent);

            // Remove the "TIME: " and "HMAC: " fields from the message content for WebSocket communication
            String contentForWebSocket = updatedContent.replaceFirst("; TIME: [^;]*", "")
                                                       .replaceFirst("; HMAC: [^;]*", "").trim();
            System.out.println("SEQ3(" + getLocalName() + "): " + seq_num);

            // Check if the neighbor is the MasterAgent
            if (neighbor == num_agents + 1) {
                // Send the message to MasterAgent
                AID masterAgent = new AID("MasterAgent", AID.ISLOCALNAME);
                msg.addReceiver(masterAgent);
                send(msg);
                System.out.println(getLocalName() + " sent message to MasterAgent" + " A: " + msg);

                // Call communicateToWebsocket() for MasterAgent
                communicateToWebsocket("MasterAgent", "ENCRYPTION", contentForWebSocket, getLocalName(), updatedTimestamp, "Communication");
                System.out.println("WEB 1(" + getLocalName() + "): " + getLocalName() + "NodeAgent" + neighbor + " W: " + contentForWebSocket);
            } else {
                // Send the message to the respective NodeAgent
                AID recNode = new AID("NodeAgent" + neighbor, AID.ISLOCALNAME);
                msg.addReceiver(recNode);
                send(msg);
                System.out.println(getLocalName() + " sent message to NodeAgent" + neighbor + " A: " + msg);

                // Call communicateToWebsocket() for NodeAgent
                communicateToWebsocket("NodeAgent" + neighbor, "ENCRYPTION", contentForWebSocket, getLocalName(), updatedTimestamp, "Communication");
                System.out.println("WEB 1(" + getLocalName() + "): " + getLocalName() + "NodeAgent" + neighbor + " W: " + contentForWebSocket);
            }
        }
    }
    
    private Map.Entry<String, String> updateTimestampInMessage(String originalContent) {
        // Get the current timestamp
        String newTimestamp = getCurrentTimestamp();

        // Extract the public key content from the original message
        String publicKeyContent = originalContent.substring(originalContent.indexOf("PUBLIC KEY: ") + "PUBLIC KEY: ".length(), originalContent.indexOf("; TIME:")).trim();

        // Construct the content to use for hash calculation with the new timestamp
        String contentToHash = "PUBLIC KEY: " + publicKeyContent + "; TIME: " + newTimestamp;

        // Recalculate the hash value with the new timestamp
        String newHMAC = generateHash(contentToHash);

        String updatedContent;
        if (originalContent.contains("; TIME:")) {
            // Replace the existing timestamp and HMAC
            updatedContent = originalContent.replaceFirst("; TIME: [^;]*", "; TIME: " + newTimestamp)
                                            .replaceFirst("; HMAC: [^;]*", "; HMAC: " + newHMAC);
        } else {
            // Append the timestamp and HMAC if they are missing
            System.out.println("WARNING: Timestamp field was missing. New TIME field added at " + newTimestamp);
            updatedContent = originalContent + "; TIME: " + newTimestamp + "; HMAC: " + newHMAC;
        }

        // Return both the updated message and the new timestamp using AbstractMap.SimpleEntry
        return new AbstractMap.SimpleEntry<>(updatedContent, newTimestamp);
    }
    
//    private void sendAcknowledgement(ACLMessage originalMsg) {
//        ACLMessage ack = new ACLMessage(ACLMessage.INFORM);
//        ack.addReceiver(getAID(getLocalName()));
//        ack.setContent("ACK:" + getLocalName());
//        send(ack);
//    }
//    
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
        System.out.println("\nMASTER AGENT: Sending message to " + chosenNodeAID.getLocalName() + ": " + "MULTICAST: " + groupName);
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
            //getMulticastGroupMembers(groupName);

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
	                System.out.println("Service Name: " + serviceDesc.getName() + ", Service Type: " + serviceDesc.getType());

	                // Get and print the members of the multicast group
	                for (Iterator<Property> e = serviceDesc.getAllProperties(); e.hasNext(); ) {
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
          } else if (line.startsWith("New Generator.")) {
              parseGenerator(line, busConnections);
          } else if (line.startsWith("New Capacitor.")) {
              parseCapacitor(line, busConnections);
          } else if (line.startsWith("New Reactor.")) {
              parseReactor(line, busConnections);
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
      addLineConnection(busConnections, bus1, bus2, lineName);
  }

  private static void parseTransformer(String line, Map<String, BusDetails> busConnections) {
      String[] parts = line.split(" ");
      String transformerName = parts[1];
      String[] buses = line.split("Buses=\\[")[1].split("\\]")[0].split(", ");
      String bus1 = buses[0];
      String bus2 = buses[1];
      addTransformerConnection(busConnections, bus1, bus2, transformerName);
  }

  private static void parseGenerator(String line, Map<String, BusDetails> busConnections) {
      String[] parts = line.split(" ");
      String generatorName = parts[1];
      String bus = parts[2].split("=")[1];
      busConnections.putIfAbsent(bus, new BusDetails());
      busConnections.get(bus).generators.add(generatorName);
  }

  private static void parseCapacitor(String line, Map<String, BusDetails> busConnections) {
      String[] parts = line.split(" ");
      String capacitorName = parts[1];
      String bus = parts[2].split("=")[1];
      busConnections.putIfAbsent(bus, new BusDetails());
      busConnections.get(bus).capacitors.add(capacitorName);
  }

  private static void parseReactor(String line, Map<String, BusDetails> busConnections) {
      String[] parts = line.split(" ");
      String reactorName = parts[1];
      String bus1 = parts[2].split("=")[1];
      String bus2 = parts[3].split("=")[1];
      addReactorConnection(busConnections, bus1, bus2, reactorName);
  }

  private static void parseSource(String line, Map<String, BusDetails> busConnections) {
      String[] parts = line.split(" ");
      String sourceName = parts[1];
      String bus = parts[2].split("=")[1];
      busConnections.putIfAbsent(bus, new BusDetails());
      busConnections.get(bus).powerSources.add(sourceName);
  }

  private static void parseLoad(String line, Map<String, BusDetails> busConnections) {
      String[] parts = line.split(" ");
      String loadName = parts[1];
      String bus = parts[2].split("=")[1];
      busConnections.putIfAbsent(bus, new BusDetails());
      busConnections.get(bus).loads.add(loadName);
  }

  private static void addLineConnection(Map<String, BusDetails> busConnections, String bus1, String bus2, String lineName) {
      if (isValidBus(bus1) && isValidBus(bus2)) {
          busConnections.putIfAbsent(bus1, new BusDetails());
          busConnections.putIfAbsent(bus2, new BusDetails());

          busConnections.get(bus1).connectedBuses.add(bus2);
          busConnections.get(bus2).connectedBuses.add(bus1);

          busConnections.get(bus1).lines.add(lineName);
          busConnections.get(bus2).lines.add(lineName);
      }
  }

  private static void addTransformerConnection(Map<String, BusDetails> busConnections, String bus1, String bus2, String transformerName) {
      if (isValidBus(bus1) && isValidBus(bus2)) {
          busConnections.putIfAbsent(bus1, new BusDetails());
          busConnections.putIfAbsent(bus2, new BusDetails());

          busConnections.get(bus1).connectedBuses.add(bus2);
          busConnections.get(bus2).connectedBuses.add(bus1);

          busConnections.get(bus1).transformers.add(transformerName);
          busConnections.get(bus2).transformers.add(transformerName);
      }
  }

  private static void addReactorConnection(Map<String, BusDetails> busConnections, String bus1, String bus2, String reactorName) {
      if (isValidBus(bus1) && isValidBus(bus2)) {
          busConnections.putIfAbsent(bus1, new BusDetails());
          busConnections.putIfAbsent(bus2, new BusDetails());

          busConnections.get(bus1).connectedBuses.add(bus2);
          busConnections.get(bus2).connectedBuses.add(bus1);

          busConnections.get(bus1).reactors.add(reactorName);
          busConnections.get(bus2).reactors.add(reactorName);
      }
  }

  private static boolean isValidBus(String bus) {
      return bus.matches("Bus[1-9]");
  }

  private static void adjustBusConnections(Map<String, BusDetails> busConnections) {
	    // Manually adjust connections and correct indirect connections
	    if (busConnections.containsKey("Bus6")) {
	        BusDetails bus6 = busConnections.get("Bus6");

	        // Remove indirect connections from Bus6
	        bus6.connectedBuses.remove("Bus3"); // Bus6 is not directly connected to Bus3
	        bus6.transformers.remove("Transformer.T3"); // Bus6 is not directly connected to Transformer.T3
	    }

	    if (busConnections.containsKey("Bus9")) {
	        BusDetails bus9 = busConnections.get("Bus9");

	        // Add direct connections to Bus9
	        if (!bus9.connectedBuses.contains("Bus6")) {
	            bus9.connectedBuses.add("Bus6"); // Add Bus6 directly to Bus9
	        }
	        if (!bus9.transformers.contains("Transformer.T3")) {
	            bus9.transformers.add("Transformer.T3"); // Add Transformer.T3 directly to Bus9
	        }

	        // Add indirect connection to Bus9 for Bus3
	        if (!bus9.connectedBuses.contains("Bus3")) {
	            bus9.connectedBuses.add("Bus3"); // Add Bus3 directly to Bus9
	        }
	    }

	    // Existing manual adjustments
	    // Remove Bus2 from Bus5
	    if (busConnections.containsKey("Bus5")) {
	        busConnections.get("Bus5").connectedBuses.remove("Bus2");
	        busConnections.get("Bus5").transformers.remove("Transformer.T2");
	    }

	    // Add Bus2 to Bus7
	    if (busConnections.containsKey("Bus7")) {
	        busConnections.get("Bus7").connectedBuses.add("Bus2");
	        busConnections.get("Bus7").transformers.add("Transformer.T2");
	    }

	    // Add Bus7 to Bus2's connections
	    if (busConnections.containsKey("Bus2")) {
	        busConnections.get("Bus2").connectedBuses.add("Bus7");
	    }

	    // Remove Bus5 from Bus2
	    if (busConnections.containsKey("Bus2")) {
	        busConnections.get("Bus2").connectedBuses.remove("Bus5");
	    }
	}


  private static void printFilteredBusDetails(Map<String, BusDetails> busConnections) {
      for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
          String bus = entry.getKey();
          if (isValidBus(bus)) {
              BusDetails details = entry.getValue();
              System.out.println(bus + " is connected to buses: " + String.join(", ", details.connectedBuses));
              System.out.println(bus + " is connected via lines: " + String.join(", ", details.lines));
              System.out.println(bus + " is connected via transformers: " + String.join(", ", details.transformers));
              System.out.println(bus + " has reactors: " + String.join(", ", details.reactors));
              System.out.println(bus + " has generators: " + String.join(", ", details.generators));
              System.out.println(bus + " has capacitors: " + String.join(", ", details.capacitors));
              System.out.println(bus + " has power sources: " + String.join(", ", details.powerSources));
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

	        // Check if the bus is connected to any transformers
	        if (!details.transformers.isEmpty()) {
	            busNames.add(bus);
	        }
	    }

	    // Sort the bus names to ensure the lower bus_id is selected
	    busNames.sort(Comparator.comparingInt(this::extractBusId));

	    // Filter out buses with the same transformer, keeping only the lower bus_id
	    List<String> multicastMembers = new ArrayList<>();
	    Set<String> usedTransformers = new HashSet<>();

	    for (String bus : busNames) {
	        BusDetails details = busConnections.get(bus);

	        // Check for unique transformers
	        for (String transformer : details.transformers) {
	            if (!usedTransformers.contains(transformer)) {
	                multicastMembers.add(bus);
	                usedTransformers.add(transformer);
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
        
        finalEdges = incrementEdges(finalEdges);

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

//        // Send a message to the selected NodeAgent
//        ACLMessage cmd = new ACLMessage(ACLMessage.PROPAGATE);
//        cmd.addReceiver(new AID(randomNode, AID.ISLOCALNAME));
//        cmd.setContent("BROADCAST: Hello from MasterAgent");
//        send(cmd);

        //System.out.println("MasterAgent sent message to " + randomNode);

    }
    
    public static List<Edge> incrementEdges(List<Edge> finalEdges) {
        List<Edge> incrementedEdges = new ArrayList<>();
        
        for (Edge edge : finalEdges) {
            int newFrom = edge.getFrom() + 1;
            int newTo = edge.getTo() + 1;
            Edge newEdge = new Edge(newFrom, newTo);
            incrementedEdges.add(newEdge);
        }
        
        return incrementedEdges;
    }

    private void sendNeighbors() {
        // Build edge details
        StringBuilder edgeDetails = new StringBuilder();
        for (Edge edge : finalEdges) {
            edgeDetails.append("EDGE:").append(edge.from).append("->").append(edge.to).append(",");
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
                    .append("[Lines:").append(String.join(", ", busDetails.lines)).append("] ")
                    .append("[Transformers:").append(String.join(", ", busDetails.transformers)).append("] ")
                    .append("[Generators:").append(String.join(", ", busDetails.generators)).append("] ")
                    .append("[Capacitors:").append(String.join(", ", busDetails.capacitors)).append("] ")
                    .append("[Reactors:").append(String.join(", ", busDetails.reactors)).append("] ")
                    .append("[PowerSources:").append(String.join(", ", busDetails.powerSources)).append("] ")
                    .append("[Loads:").append(String.join(", ", busDetails.loads)).append("]");
            }

            // Send the specific bus details, edge details, and Transformer Multicast group name to the node agent
            ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
            msg.addReceiver(new AID(nodeName, AID.ISLOCALNAME));
            msg.setContent("GRAPH:" + edgeDetails.toString() + ";BUS_DETAILS:" + busDetailsString.toString() + ";TRANSFORMER_MULTICAST:" + transformerGroupName);
            send(msg);
        }
        
        for (Edge edge : finalEdges) {
            if (edge.from == MasterAgentID && edge.to != MasterAgentID) {
                if (!masterAgentNeighbors.contains(edge.to)) {
                    masterAgentNeighbors.add(edge.to);
                    
                 // Check if the neighbor is the MasterAgent
                    if (edge.to == num_agents + 1) {
                        // Store MasterAgent with an initial sequence number of 0
                        seq_num.put("MasterAgent", 0);
                    } else {
                        // Store other NodeAgents with an initial sequence number of 0
                        seq_num.put("NodeAgent" + edge.to, 0);
                    }
                }else if (edge.to == num_agents + 1) {
                    if (!masterAgentNeighbors.contains(edge.from) && edge.from != num_agents + 1) {
                    	masterAgentNeighbors.add(edge.from);
                        // Populate the seq_num map with neighbors and initial sequence number of 0
                        seq_num.put("NodeAgent" + edge.from, 0);
                    }
                }
            }
        }
        
     // Add itself to the seq_num map with an initial sequence number of 0
        seq_num.put(getLocalName(), 0);
        System.out.println("MasterAgentID Neigbours: " + masterAgentNeighbors);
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
//        System.out.println("\nMASTER AGENT: Sending Unicast to NodeAgent" + randomSenderId);
    }

//    private List<String> findNeighbors(String nodeName) {
//        List<String> neighbors = new ArrayList<>();
//        for (Edge edge : finalEdges) {
//            if (("NodeAgent" + edge.from).equals(nodeName)) {
//                neighbors.add("NodeAgent" + edge.to);
//            }
//        }
//        return neighbors;
//    }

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
        
        public int getFrom() {
            return from;
        }

        public int getTo() {
            return to;
        }

        @Override
        public String toString() {
            return "Edge{" + "from=" + from + ", to=" + to + '}';
        }
    }
    
    public static class BusDetails {
        public Set<String> connectedBuses = new HashSet<>();
        public Set<String> lines = new HashSet<>();
        public Set<String> transformers = new HashSet<>();
        public Set<String> reactors = new HashSet<>();
        public Set<String> generators = new HashSet<>();
        public Set<String> capacitors = new HashSet<>();
        public Set<String> powerSources = new HashSet<>();
        public Set<String> loads = new HashSet<>();
    }
    
    
    
}