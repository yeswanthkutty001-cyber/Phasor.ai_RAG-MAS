package demo;

import jade.core.AID;
import jade.core.Agent;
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
import jade.wrapper.AgentController;
import jade.wrapper.ContainerController;
import java.util.*;
import java.util.stream.Collectors;

import org.json.JSONObject;

import demo.MasterAgent.Edge;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

public class NodeAgent extends Agent {

    private double x, y;
    private List<Integer> neighbors = new ArrayList<>();
    private Set<String> receivedMessages = new HashSet<>();
    private List<Coordinate> subAgentCoordinates = new ArrayList<>();
    private List<Edge> edgeList = new ArrayList<>();
    protected WebSocketJavaClient cassandraClient;
    protected WebSocketJavaClient HMIClient;
    private List<String> connectedBuses;
    protected List<String> lines;
    protected List<String> transformers;
    protected List<String> generators;
    protected List<String> capacitors;
    protected List<String> reactors;
    protected List<String> powerSources;
    protected List<String> loads;
    protected Map<String, List<String>> busDetailsMap = new HashMap<>();
    private Map<String, Integer> seq_num = new HashMap<>();
    private String transformerMulticast;
    private int nodeAgentId;
    private int num_agents = MasterAgent.num_agents;
    private PublicKey publicKey;
    private PrivateKey privateKey;

    // Maps for storing symmetric keys and HMAC keys per agent
    private Map<String, SecretKey> symmetricKeys = new HashMap<>();
    private Map<String, String> hmacKeys = new HashMap<>();
    
    private static final Logger logger = MasterAgent.logger;
    protected static final String cassandraClientIP = MasterAgent.cassandraClientIP;
    protected static final String HMIClientIP = MasterAgent.HMIClientIP;
    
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
                logger.severe("NodeAgent ID not found.");
            }
        }

        x = Math.random() * 10;
        y = Math.random() * 10;

        System.out.println(getAID().getName() + " is ready at (" + x + ", " + y + ") with BusId:" + nodeAgentId + " .");
        logger.info(getAID().getName() + " is ready at (" + x + ", " + y + ") with BusId:" + nodeAgentId + " .");

        createSubAgents();
        sendCoordinatesToMaster();
        addBehaviour(new HandleIncomingMessagesBehaviour());

        // Call initWebSocketClient after printing keys
        addBehaviour(new WakerBehaviour(this, 3000) {
            @Override
            protected void onWake() {
                initWebSocketClients();

            }
        });
        addBehaviour(new WakerBehaviour(this, 5000) {
            @Override
            protected void onWake() {
                generateAsymmetricKeyPair();
                addBehaviour(new SendPublicKeyBehaviour()); // Call SendPublicKeyBehaviour after generating the key pair
            }
        });

        addBehaviour(new PrintSymmetricAndHMACKeys(this, 9000)); // 5000 milliseconds = 5 seconds
        addBehaviour(new SendMessageBehaviour(this, 10000));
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
            logger.info(getLocalName() + ": Symmetric Keys:");
            for (Map.Entry<String, SecretKey> entry : symmetricKeys.entrySet()) {
                String nodeAgentID = entry.getKey();
                SecretKey key = entry.getValue();
                String encodedKey = Base64.getEncoder().encodeToString(key.getEncoded());
                System.out.println("SK  NodeAgent: " + nodeAgentID + " -> Symmetric Key: " + encodedKey);
                logger.info("SK  NodeAgent: " + nodeAgentID + " -> Symmetric Key: " + encodedKey);
            }
            System.out.println("Total Symmetric Keys stored: " + symmetricKeys.size());
            logger.info("Total Symmetric Keys stored: " + symmetricKeys.size());

            // Print stored HMAC Keys
            System.out.println(getLocalName() + ": HMAC Keys:");
            logger.info(getLocalName() + ": HMAC Keys:");
            for (Map.Entry<String, String> entry : hmacKeys.entrySet()) {
                String nodeAgentID = entry.getKey();
                String key = entry.getValue();
                System.out.println("HK  NodeAgent: " + nodeAgentID + " -> HMAC Key: " + key);
                logger.info("HK  NodeAgent: " + nodeAgentID + " -> HMAC Key: " + key);
            }
            System.out.println("Total HMAC Keys stored: " + hmacKeys.size());
            logger.info("Total HMAC Keys stored: " + hmacKeys.size());
        }
    }

    // Method to set HMAC key for a specific nodeAgentID
    protected void setHMACKey(String nodeAgentID, String hmacKey) {
        hmacKeys.put(nodeAgentID, hmacKey);
        System.out.println(getLocalName() + ": HMAC Key set for " + nodeAgentID);
        logger.info(getLocalName() + ": HMAC Key set for " + nodeAgentID);
    }

    // Method to set Symmetric key for a specific nodeAgentID
    protected void setSymmetricKey(String nodeAgentID, SecretKey symmetricKey) {
        symmetricKeys.put(nodeAgentID, symmetricKey);
        System.out.println(getLocalName() + ": Symmetric Key set for " + nodeAgentID);
        logger.info(getLocalName() + ": Symmetric Key set for " + nodeAgentID);
    }

    // Method to get HMAC key for a specific nodeAgentID
    protected String getHMACKey(String nodeAgentID) {
        return hmacKeys.get(nodeAgentID);
    }

    // Method to get Symmetric key for a specific nodeAgentID
    protected SecretKey getSymmetricKey(String nodeAgentID) {
        return symmetricKeys.get(nodeAgentID);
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
            logger.info(getLocalName() + ": Asymmetric Key Generated");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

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
    logger.info("WEBSOCKET(" + source + "): " + webSocketRequest.toString());
    cassandraClient.send(webSocketRequest.toString());
    System.out.println(source + ": WebSocket Request Sent: " + webSocketRequest.toString());
    logger.info(source + ": WebSocket Request Sent: " + webSocketRequest.toString());
}

    // Refactor the SendPublicKeyBehaviour class to use the new function
    private class SendPublicKeyBehaviour extends OneShotBehaviour {
        @Override
        public void action() {
            // Get the public key and current timestamp
            String publicKeyString = Base64.getEncoder().encodeToString(publicKey.getEncoded());
            String timestamp = getCurrentTimestamp(); // Get the current timestamp in the required format

            // Construct the message content to be hashed
            String contentToHash = "PUBLIC KEY: " + publicKeyString + "; TIME: " + timestamp;
            System.out.println("SEND 1(" + getLocalName() + "): " + contentToHash);
            logger.info("SEND 1(" + getLocalName() + "): " + contentToHash);
            // Generate the hash for the entire content including the timestamp
            String hashValue = generateHash(contentToHash); // Generate hash using a common algorithm
            System.out.println("SEND 2(" + getLocalName() + "): " + hashValue);
            logger.info("SEND 2(" + getLocalName() + "): " + hashValue);
            // Construct the final ACL message content with the public key, timestamp, and
            // hash
            String messageContent = "BROADCAST: " + contentToHash + "; HMAC: " + hashValue;

            // Send the ACL message
            ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
            msg.addReceiver(getAID(getLocalName())); // Send to itself
            msg.setContent(messageContent); // Set the content to the constructed message
            send(msg);
            System.out.println(getLocalName() + ": Public Key Sent with Timestamp and HMAC");
            logger.info(getLocalName() + ": Public Key Sent with Timestamp and HMAC");

            // Prepare WebSocket message content
            String webSocketMessageContent = "BROADCAST: PUBLIC KEY: " + publicKeyString;

            // Use the communicateToWebsocket function to send the WebSocket communication
            // request
            communicateToWebsocket(getLocalName(), "ENCRYPTION", webSocketMessageContent, getLocalName(), timestamp,
                    "Communication");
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

    protected String getCurrentTimestamp() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
        return sdf.format(new Date());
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

    // NodeAgent.java

    private void initWebSocketClients() {
        try {
            // Connect to the Python-Cassandra server
            cassandraClient = new WebSocketJavaClient(
                new URI("ws://" + cassandraClientIP + ":8765"), nodeAgentId, this, "Cassandra");
            cassandraClient.connect();

            // Connect to the other laptop within the same LAN
            HMIClient = new WebSocketJavaClient(
                new URI("ws://" + HMIClientIP + ":8765"), nodeAgentId, this, "HMI");
            HMIClient.connect();

        } catch (URISyntaxException e) {
            e.printStackTrace();
        }
    }



    private class SendMessageBehaviour extends TickerBehaviour {

        public SendMessageBehaviour(Agent a, long period) {
            super(a, period);
        }

        protected void onTick() {
            try {
                System.out.println(getLocalName() + ": Requesting Data from Cassandra");
                logger.info(getLocalName() + ": Requesting Data from Cassandra");

                // Retrieve bus-specific data
                String busName = getLocalName().replace("NodeAgent", "bus");

                // Collect all connected objects (lines, transformers, generators, capacitors,
                // reactors, loads, sources)
                List<String> connectedObjects = new ArrayList<>();

                if (lines != null && !lines.isEmpty()) {
                    connectedObjects.addAll(lines);
                }
                if (transformers != null && !transformers.isEmpty()) {
                    connectedObjects.addAll(transformers);
                }
                if (generators != null && !generators.isEmpty()) {
                    connectedObjects.addAll(generators);
                }
                if (capacitors != null && !capacitors.isEmpty()) {
                    connectedObjects.addAll(capacitors);
                }
                if (reactors != null && !reactors.isEmpty()) {
                    connectedObjects.addAll(reactors);
                }
                if (loads != null && !loads.isEmpty()) {
                    connectedObjects.addAll(loads);
                }
                if (powerSources != null && !powerSources.isEmpty()) {
                    connectedObjects.addAll(powerSources);
                }

                // Convert the list of connectedObjects to a string, separated by commas
                StringBuilder connectedObjectsString = new StringBuilder();
                if (!connectedObjects.isEmpty()) {
                    connectedObjectsString.append(String.join(", ", connectedObjects));
                }

                // Prepare the request JSON object
                JSONObject request = new JSONObject();
                request.put("requestType", "Value"); // Example request type
                request.put("ConnectedObjects", connectedObjectsString.toString()); // Connected objects field
                request.put("Source", busName); // Example bus_id

                // Send the request to the WebSocket server
                cassandraClient.send(request.toString());

                // Output for debugging
                System.out.println("Request sent: " + request.toString());
                logger.info("Request sent: " + request.toString());

            } catch (Exception e) {
                e.printStackTrace();
            }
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
                    } else if (content.startsWith("requestType=NearbyFault")) {
                        // Parse the content to extract FaultType, FaultObject, and Source
                        String[] parts = content.split(";");
                        String faultType = null;
                        String faultObject = null;
                        String source = null;

                        for (String part : parts) {
                            if (part.startsWith("FaultType=")) {
                                faultType = part.split("=")[1];
                            } else if (part.startsWith("FaultObject=")) {
                                faultObject = part.split("=")[1];
                            } else if (part.startsWith("Source=")) {
                                source = part.split("=")[1];
                            }
                        }

                        // Check if the faultObject is within the connected line objects
                        if (isFaultObjectConnected(faultObject)) {
                            if (cassandraClient != null && cassandraClient.isOpen()) {
                                // Prepare JSON object for the WebSocket message
                                JSONObject jsonMessage = new JSONObject();
                                jsonMessage.put("requestType", "Fault");
                                jsonMessage.put("tripRelay", true);
                                jsonMessage.put("faultType", faultType);
                                jsonMessage.put("faultObject", faultObject);
                                jsonMessage.put("Source", "Bus" + nodeAgentId);

                                // Convert JSON object to string
                                String webSocketMessage = jsonMessage.toString();

                                // Send WebSocket message
                                cassandraClient.send(webSocketMessage);
                                System.out.println("Sent WebSocket message: " + webSocketMessage);
                                logger.info("Sent WebSocket message: " + webSocketMessage);
                            } else {
                                System.out.println("WebSocket client not connected.");
                                logger.severe("WebSocket client not connected.");
                            }
                        } else {
                            // If not, print the message as notification received
                            System.out.println("Notification received: " + content);
                            logger.info("Notification received: " + content);
                        }
                    } else if (msg.getContent().startsWith("SYMMETRIC_AND_HMAC_KEYS: ")) {
                        try {
                            System.out.println("SYM 1(" + getLocalName() + "): " + msg.getContent());
                            logger.info("SYM 1(" + getLocalName() + "): " + msg.getContent());

                            // Extract the portion before the "; HMAC:" which contains the encrypted
                            // symmetric and HMAC keys
                            String encryptedMessage = msg.getContent().substring("SYMMETRIC_AND_HMAC_KEYS: ".length(),
                                    msg.getContent().indexOf("; HMAC:")).trim();
                            System.out.println("SYM 2(" + getLocalName() + "): " + encryptedMessage);
                            logger.info("SYM 2(" + getLocalName() + "): " + encryptedMessage);

                            // Extract the received HMAC from the message
                            String receivedHMAC = msg.getContent()
                                    .substring(msg.getContent().indexOf("; HMAC: ") + "; HMAC: ".length()).trim();

                            // Recalculate the HMAC using the received encrypted message
                            String recalculatedHMAC = generateHash("SYMMETRIC_AND_HMAC_KEYS: " + encryptedMessage);

                            // Validate the received HMAC with the recalculated HMAC
                            if (recalculatedHMAC.equals(receivedHMAC)) {
                                System.out.println(getLocalName() + ": HMAC validation successful.");
                                logger.info(getLocalName() + ": HMAC validation successful.");

                                // Decrypt the message to extract the symmetric key, HMAC key, and timestamp
                                Map<String, String> keyMap = decryptSymmetricKey(privateKey, encryptedMessage);

                                if (keyMap != null) {
                                    String decryptedSymmetricKey = keyMap.get("SYMMETRIC KEY");
                                    String decryptedHMACKey = keyMap.get("HMAC KEY");
                                    String timestamp = keyMap.get("TIME");

                                    // Convert the decrypted symmetric key to the appropriate format and store it
                                    SecretKey finalSymmetricKey = new SecretKeySpec(
                                            Base64.getDecoder().decode(decryptedSymmetricKey), "AES");
                                    hmacKeys.put(senderName, decryptedHMACKey);

                                    // Store the decrypted symmetric key
                                    symmetricKeys.put(senderName, finalSymmetricKey);

                                    System.out.println(getLocalName() + ": Successfully received and stored keys from "
                                            + senderName);
                                    logger.info(getLocalName() + ": Successfully received and stored keys from "
                                            + senderName);
                                    System.out.println(getLocalName() + ": SymmetricKeys=" + symmetricKeys);
                                    logger.info(getLocalName() + ": SymmetricKeys=" + symmetricKeys);
                                    System.out.println(getLocalName() + ": HMACKeys=" + hmacKeys);
                                    logger.info(getLocalName() + ": HMACKeys=" + hmacKeys);
                                    System.out.println(getLocalName() + ": Received timestamp: " + timestamp);
                                    logger.info(getLocalName() + ": Received timestamp: " + timestamp);

                                    // Prepare the message for WebSocket communication without the "TIME: " and
                                    // "HMAC:" fields
                                    // String messageForWebSocket = encryptedMessage.replaceFirst("; TIME: [^;]*",
                                    // "").trim();

                                    String contentToWebsocket = content
                                            .substring(0, content.indexOf("; HMAC:") + "; HMAC:".length()).trim();

                                    // Call communicateToWebsocket() to acknowledge the receipt of the symmetric and
                                    // HMAC keys
                                    communicateToWebsocket(senderName, "ENCRYPTION", contentToWebsocket, getLocalName(),
                                            timestamp, "Acknowledgement");

                                } else {
                                    System.out.println(
                                            getLocalName() + ": Error in decrypting the symmetric and HMAC keys.");
                                    logger.severe(getLocalName() + ": Error in decrypting the symmetric and HMAC keys.");
                                }
                            } else {
                                System.out.println(
                                        getLocalName() + ": HMAC validation failed. Message integrity compromised.");
                                logger.severe(getLocalName() + ": HMAC validation failed. Message integrity compromised.");
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                            System.out.println(
                                    getLocalName() + ": Error in processing received symmetric and HMAC keys.");
                            logger.severe(getLocalName() + ": Error in processing received symmetric and HMAC keys.");
                        }
                    }
                } else if (msg.getPerformative() == ACLMessage.REQUEST) {
                    if (content.equals("UNICAST")) {
                        // chooseReceiverAndSendMessage();
                    }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("VALUE:")) {
                    // Extract the encrypted message and HMAC from the content
                    System.out.println("VALUE MESSAGE RECEIVED " + getLocalName() + " FROM " + senderName);
                    
                    // Remove the "VALUE: " prefix and trim the content
                    String messageWithoutPrefix = content.substring("VALUE:".length()).trim();
                    
                    // Find the index where the HMAC part starts
                    int hmacIndex = messageWithoutPrefix.indexOf("; HMAC:");
                    
                    // Ensure the index is valid
                    if (hmacIndex == -1) {
                        System.out.println("Invalid message format. Missing '; HMAC:'");
                        logger.severe("Invalid message format. Missing '; HMAC:'");
                        return;
                    }

                    // Call decryptMessage to handle decryption and HMAC verification internally
                    String decryptedData = decryptMessage(messageWithoutPrefix, senderName);
                    if (decryptedData == null) {
                        System.out.println("Decryption failed or HMAC verification failed.");
                        logger.severe("Decryption failed or HMAC verification failed.");
                        return;
                    }
                    
                    System.out.println("DECRYPT DATA(" + getLocalName() + "): " + decryptedData);
                    logger.info("DECRYPT DATA(" + getLocalName() + "): " + decryptedData);
                    
                    // Extract the path from the decrypted data
                    int pathIndex = decryptedData.indexOf("; PATH:");
                    int timeIndex = decryptedData.indexOf("; TIME:");
                    
                    System.out.println("INDEX(" + getLocalName() + "): " + pathIndex + " " + timeIndex);

                    if (pathIndex != -1 && timeIndex != -1) {
                        // Extract the actual message content
                        String messageContent = decryptedData.substring(0, pathIndex).trim();

                        // Extract path string
                        String pathStr = decryptedData.substring(pathIndex + "; PATH:".length(), timeIndex).trim();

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

                        // Remove the first element from the path
                        if (!path.isEmpty()) {
                            path.remove(0);
                        }

                        // Convert the updated path list back to a string format
                        String updatedPathStr = path.toString();

                        // Reconstruct the decryptedData with the updated path
                        String updatedDecryptedData = messageContent + "; PATH: " + updatedPathStr + "; TIME: " + decryptedData.substring(timeIndex + "; TIME:".length()).trim();

                        System.out.println("UPDATED DECRYPT DATA(" + getLocalName() + "): " + updatedDecryptedData);
                        logger.info("UPDATED DECRYPT DATA(" + getLocalName() + "): " + updatedDecryptedData);

                        // Retrieve the symmetric key for the sender
                        SecretKey encryptionKey = symmetricKeys.get(senderName);
                        if (encryptionKey == null) {
                            System.out.println("No encryption key found for sender: " + senderName);
                            logger.severe("No encryption key found for sender: " + senderName);
                            return;
                        }

                        // Call communicateToWebsocket to send an acknowledgment
                        communicateToWebsocket(
                            senderName + "; PATH: " + updatedPathStr, // receiver_bus_id
                            "VALUE", // messageType
                            messageContent, // message (without "; HMAC:" value)
                            getLocalName(), // source
                            decryptedData.substring(timeIndex + "; TIME:".length()).trim(), // timestamp extracted from decrypted message
                            "Acknowledgement" // requestType
                        );

                        // Continue processing with decrypted data and updated path
                        propagateMessage(updatedDecryptedData, senderName);

                    } else {
                        // Handle error if "; PATH:" is not found
                        System.out.println("Invalid decrypted message format. Missing '; PATH:'");
                        logger.severe("Invalid decrypted message format. Missing '; PATH:'");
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
                        logger.info(getAID().getLocalName() + " already received this multicast message, not processing.");
                    }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("IPMSG:")) {
                    if (!receivedMessages.contains(messageID)) {
                        receivedMessages.add(messageID);

                        // Extract message content and node-specific data
                        int pathIndex = content.indexOf("; PATH:");
                        int goalIndex = content.indexOf("; GOAL:");
                        if (pathIndex != -1 && goalIndex != -1) {
                            // Extract message content
                            String messageContent = content.substring("IPMSG:".length(), goalIndex);

                            // Extract node-specific data string
                            String goalDataStr = content.substring(goalIndex + "; GOAL:".length(), pathIndex).trim();
                            String nodeDataStr = content.substring(pathIndex + "; PATH:".length()).trim();

                            // Check if the path is empty "{}"
                            if (nodeDataStr.equals("{}")) {
                                System.out.println("Multicast transmission complete. No more forwarding.");
                                logger.info("Multicast transmission complete. No more forwarding.");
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
                            System.out.println("Invalid IP message format. Missing '; PATH:' or '; GOAL:'");
                            logger.severe("Invalid IP message format. Missing '; PATH:' or '; GOAL:'");
                        }
                    } else {
                        // Optionally log or handle duplicate message
                        System.out.println(
                                getAID().getLocalName() + " already received this IP message, not processing.");
                        logger.severe(getAID().getLocalName() + " already received this IP message, not processing.");
                    }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("BROADCAST:")) {
                    if (!receivedMessages.contains(messageID)) {
                        receivedMessages.add(messageID);
                        System.out.println("SEQ1(" + getLocalName() + "): " + seq_num);
                        logger.info("SEQ1(" + getLocalName() + "): " + seq_num);
                        // Extract the content without the "BROADCAST:" prefix
                        String splicedContent = content.substring("BROADCAST:".length()).trim();

                        // Extract the received hash value from the message
                        String receivedHash = content.substring(content.lastIndexOf("; HMAC:") + 8).trim();
                        String contentToValidate = splicedContent.substring(0, splicedContent.lastIndexOf("; HMAC:"))
                                .trim(); // Extract content part excluding the hash
                        String recalculatedHash = generateHash(contentToValidate);

                        // Extract the content part excluding the hash and timestamp
                        String contentToWebsocket = content.substring(0, splicedContent.lastIndexOf("; TIME:"))
                                .trim();

                        if (receivedHash.equals(recalculatedHash)) {

                            int sequenceNumber = seq_num.getOrDefault(senderName, 0);
                            seq_num.put(senderName, sequenceNumber - 1);
                            System.out.println("SEQ4(" + getLocalName() + "): " + seq_num);
                            logger.info("SEQ4(" + getLocalName() + "): " + seq_num);

                            // Extract the timestamp from the content
                            String extractedTimestamp = contentToValidate
                                    .substring(contentToValidate.lastIndexOf("; TIME:") + 7).trim();

                            // Send acknowledgment using the communicateToWebsocket function
                            try {

                                // Call the communicateToWebsocket function
                                communicateToWebsocket(
                                        senderName, // receiver_bus_id
                                        "ENCRYPTION", // message_type
                                        contentToWebsocket, // message
                                        getLocalName(),
                                        extractedTimestamp, // timestamp (parsed from content)
                                        "Acknowledgement" // requestType

                                );
                                System.out.println("ACK: BROADCAST " + getLocalName() + splicedContent);
                                logger.info("ACK: BROADCAST " + getLocalName() + splicedContent);

                            } catch (Exception e) {
                                e.printStackTrace();
                            }

                            // Create a new ACLMessage with the spliced content
                            ACLMessage splicedMsg = msg.createReply();
                            splicedMsg.setPerformative(ACLMessage.PROPAGATE);
                            splicedMsg.setContent(splicedContent);

                            // Forward the spliced message to neighbors
                            forwardMessageToNeighbors(splicedMsg);

                        } else {
                            System.out
                                    .println("ERROR: Data corrupted. Received hash does not match recalculated hash.");
                            logger.severe("ERROR: Data corrupted. Received hash does not match recalculated hash.");
                        }
                    } else {
                        // Optionally log or handle duplicate message
                        // System.out.println(getAID().getLocalName() + " already received this message,
                        // not forwarding.");
                    }
                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("PUBLIC KEY: ")) {
                    try {
                        System.out.println("PUBLIC 1(" + getLocalName() + "): " + senderName + " " + msg.getContent());
                        logger.info("PUBLIC 1(" + getLocalName() + "): " + senderName + " " + msg.getContent());
                        // Extract the public key, timestamp, and HMAC from the message
                        String publicKeyContent = content.substring("PUBLIC KEY: ".length(), content.indexOf("; TIME:"))
                                .trim();
                        System.out.println("PUBLIC 2(" + getLocalName() + "): " + publicKeyContent);
                        logger.info("PUBLIC 2(" + getLocalName() + "): " + publicKeyContent);
                        String timestamp = content
                                .substring(content.indexOf("; TIME:") + "; TIME:".length(), content.indexOf("; HMAC:"))
                                .trim();
                        System.out.println("PUBLIC 3(" + getLocalName() + "): " + timestamp);
                        logger.info("PUBLIC 3(" + getLocalName() + "): " + timestamp);
                        String receivedHash = content.substring(content.indexOf("; HMAC:") + "; HMAC:".length()).trim();
                        System.out.println("PUBLIC 4(" + getLocalName() + "): " + receivedHash);
                        logger.info("PUBLIC 4(" + getLocalName() + "): " + receivedHash);

                        // Prepare the content for hash validation using PUBLIC KEY and TIME
                        String contentToValidate = "PUBLIC KEY: " + publicKeyContent + "; TIME: " + timestamp;
                        System.out.println("PUBLIC 5(" + getLocalName() + "): " + contentToValidate);
                        logger.info("PUBLIC 5(" + getLocalName() + "): " + contentToValidate);
                        String recalculatedHash = generateHash(contentToValidate);
                        System.out.println("PUBLIC 6(" + getLocalName() + "): " + recalculatedHash);
                        logger.info("PUBLIC 6(" + getLocalName() + "): " + recalculatedHash);

                        String contentToWebsocket = content
                                .substring(0, content.indexOf("; TIME:") + "; TIME:".length()).trim();

                        // Validate the hash
                        if (receivedHash.equals(recalculatedHash)) {
                            System.out.println(getLocalName() + ": Hash validated successfully.");
                            logger.info(getLocalName() + ": Hash validated successfully.");

                            // Call communicateToWebsocket() with the parameters
                            communicateToWebsocket(
                                    senderName, // receiver_bus_id
                                    "ENCRYPTION", // messageType
                                    contentToWebsocket, // message (use the content of the received message excluding
                                                        // HMAC and TIME)
                                    getLocalName(), // source
                                    timestamp, // timestamp (extracted from the received message)
                                    "Acknowledgement" // requestType

                            );

                            // Decode the public key from the received message
                            byte[] publicKeyBytes = Base64.getDecoder().decode(publicKeyContent);
                            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
                            X509EncodedKeySpec keySpec = new X509EncodedKeySpec(publicKeyBytes);
                            PublicKey receiverPublicKey = keyFactory.generatePublic(keySpec);
                            System.out.println(getLocalName() + " received public key from " + senderName);
                            logger.info(getLocalName() + " received public key from " + senderName);

                            // Generate Symmetric and HMAC keys for the senderAgent
                            SecretKey symmetricKey = generateSymmetricKey();
                            setSymmetricKey(senderName, symmetricKey);

                            String hmacKey = generateHMACKey();
                            setHMACKey(senderName, hmacKey);

                            // Format the keys into a single message string with timestamp
                            String currentTimestamp = getCurrentTimestamp();
                            String keyMessage = "SYMMETRIC KEY: "
                                    + Base64.getEncoder().encodeToString(symmetricKey.getEncoded()) +
                                    "; HMAC KEY: " + hmacKey +
                                    "; TIME: " + currentTimestamp;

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
                            System.out.println(
                                    getLocalName() + " sent encrypted keys to " + senderName + "A: " + responseMsg);
                            logger.info(getLocalName() + " sent encrypted keys to " + senderName + "A: " + responseMsg);

                            // Call communicateToWebsocket() with necessary parameters
                            communicateToWebsocket(
                                    senderName, // receiver_bus_id
                                    "ENCRYPTION", // messageType
                                    messageToHash, // message
                                    getLocalName(), // source
                                    currentTimestamp, // timestamp
                                    "Communication" // requestType

                            );

                        } else {
                            // If the hashes do not match, print an error message
                            System.out.println("ERROR: Data corruption. Hash value mismatch.");
                            logger.severe("ERROR: Data corruption. Hash value mismatch.");
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            } else {
                block();
            }
        }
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

//    private void sendEncryptedSymmetricKey(String encryptedSymmetricKey, String encryptedHMACKey,
//            String senderAgentName) {
//        ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
//        msg.addReceiver(new AID(senderAgentName, AID.ISLOCALNAME));
//        msg.setContent("SYMMETRIC KEY: " + encryptedSymmetricKey + "; HMAC KEY: " + encryptedHMACKey);
//        send(msg);
//        System.out.println(getLocalName() + ": Encrypted Symmetric Key and HMAC Key Sent to " + senderAgentName
//                + " with content: " + msg.getContent());
//    }

    private Map<String, String> decryptSymmetricKey(PrivateKey privateKey, String encryptedMessage) {
        try {
            System.out.println("DEC 1(" + getLocalName() + "): " + encryptedMessage);
            logger.info("DEC 1(" + getLocalName() + "): " + encryptedMessage);
            Cipher cipher = Cipher.getInstance("RSA");
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] decodedMessage = Base64.getDecoder().decode(encryptedMessage);
            byte[] decryptedBytes = cipher.doFinal(decodedMessage);
            String decryptedContent = new String(decryptedBytes);
            System.out.println("DEC 2(" + getLocalName() + "): " + decryptedContent);
            logger.info("DEC 2(" + getLocalName() + "): " + decryptedContent);
            // Split the decrypted content into its components
            Map<String, String> keyMap = new HashMap<>();
            keyMap.put("SYMMETRIC KEY",
                    decryptedContent.substring(decryptedContent.indexOf("SYMMETRIC KEY: ") + "SYMMETRIC KEY: ".length(),
                            decryptedContent.indexOf("; HMAC KEY:")).trim());
            keyMap.put("HMAC KEY",
                    decryptedContent.substring(decryptedContent.indexOf("; HMAC KEY: ") + "; HMAC KEY: ".length(),
                            decryptedContent.indexOf("; TIME:")).trim());
            keyMap.put("TIME",
                    decryptedContent.substring(decryptedContent.indexOf("; TIME: ") + "; TIME: ".length()).trim());

            return keyMap;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    // private String decryptMessage(String encryptedMessage, SecretKey
    // symmetricKey) {
    // try {
    // // Initialize the cipher for decryption
    // Cipher cipher = Cipher.getInstance("AES");
    // cipher.init(Cipher.DECRYPT_MODE, symmetricKey);
    //
    // // Decode the Base64 encoded encrypted message
    // byte[] decodedBytes = Base64.getDecoder().decode(encryptedMessage);
    //
    // // Perform decryption
    // byte[] decryptedBytes = cipher.doFinal(decodedBytes);
    //
    // // Convert decrypted bytes to string and return
    // return new String(decryptedBytes);
    // } catch (Exception e) {
    // e.printStackTrace();
    // }
    // return null;
    // }

    private String decryptMessage(String message, String senderLocalName) {
        try {
        	System.out.println("DECRYPT(" + getLocalName() + "): " + message + " " + senderLocalName);
        	logger.info("DECRYPT(" + getLocalName() + "): " + message + " " + senderLocalName);
            // Extract the encrypted message and received HMAC value
            String[] parts = message.split("; HMAC: ");
            if (parts.length != 2) {
            	logger.severe("Invalid message format. Expected '; HMAC:'");
                throw new IllegalArgumentException("Invalid message format. Expected '; HMAC:'");
            }

            String encryptedData = parts[0].trim();
            String receivedHMAC = parts[1].trim();
            
            System.out.println("DECRYPT 2(" + getLocalName() + "): " + " EncryptedData: " + encryptedData + " ReceivedHMAC: " + receivedHMAC);

            // Retrieve the HMAC key for the sender
            String hmacKey = hmacKeys.get(senderLocalName);
            if (hmacKey == null) {
            	logger.severe("No HMAC key found for sender: " + senderLocalName);
                throw new IllegalArgumentException("No HMAC key found for sender: " + senderLocalName);
            }

            // Verify the HMAC
            String calculatedHMAC = generateHMAC(encryptedData, hmacKey);
            if (!calculatedHMAC.equals(receivedHMAC)) {
                System.out.println("HMAC verification failed. Data integrity compromised.");
                logger.severe("HMAC verification failed. Data integrity compromised.");
                return null;
            }
            
            System.out.println("HMAC Verification Passed.");
            logger.info("HMAC Verification Passed.");

            // Retrieve the symmetric key for the sender
            SecretKey symmetricKey = symmetricKeys.get(senderLocalName);
            if (symmetricKey == null) {
            	logger.severe("No symmetric key found for sender: " + senderLocalName);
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

            if (dataQuality) {
                System.out.println("WARNING: Data quality is false. Possible data reliability issues.");
            }

            return decryptedData;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private boolean isFaultObjectConnected(String faultObject) {
        // Check if the faultObject is within the lines list
        if (lines != null && !lines.isEmpty()) {
            for (String line : lines) {
                if (line.trim().equalsIgnoreCase(faultObject)) {
                    return true;
                }
            }
        }
        return false;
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
            logger.info("Goal node message received at NodeAgent" + nodeAgentId);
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
                logger.info("Updated Node-Specific Data: " + updatedNodeSpecificData);
            }

            // Forward the message to neighbors
            for (int toNode : neighbors) {
                // Construct the updated message with the new path and goal
                String updatedMessage = "IPMSG:" + messageContent + ";GOAL: " + updatedGoalList.toString() + "; PATH: "
                        + updatedNodeSpecificData.toString();

                // Create and send the ACL message
                ACLMessage message = new ACLMessage(ACLMessage.PROPAGATE);
                message.setContent(updatedMessage);
                message.addReceiver(new AID("NodeAgent" + toNode, AID.ISLOCALNAME));
                send(message);

                System.out.println("Forwarded message to NodeAgent" + toNode + ": " + updatedMessage);
                logger.info("Forwarded message to NodeAgent" + toNode + ": " + updatedMessage);
            }
        } else {
            // Print this message only if the node is not a goal node
            if (!isGoalNode) {
                System.out.println("No node-specific data for current node ID " + nodeAgentId);
                logger.info("No node-specific data for current node ID " + nodeAgentId);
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
            logger.info("Multicast group '" + groupName + "' created with members: " + initialMembers);
            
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
                    logger.info("Added " + agent.getLocalName() + " to multicast group '" + groupName + "'");
                    return; // Exit after successfully adding
                }
            } else {
                System.out.println("Multicast group '" + groupName + "' not found.");
                logger.severe("Multicast group '" + groupName + "' not found.");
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
                    logger.info("Removed " + agent.getLocalName() + " from multicast group '" + groupName + "'");
                    return; // Exit after successfully removing
                }
            } else {
                System.out.println("Multicast group '" + groupName + "' not found.");
                logger.severe("Multicast group '" + groupName + "' not found.");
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
                    logger.info("Service Name: " + serviceDesc.getName() + ", Service Type: " + serviceDesc.getType());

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
                                logger.info("NodeAgent: " + member.getName());
                            } else if (value instanceof String) {
                                // If the value is a String, create a new AID from it
                                AID member = new AID((String) value, AID.ISLOCALNAME);
                                members.add(member);
                                System.out.println("NodeAgent: " + member.getName());
                                logger.info("NodeAgent: " + member.getName());
                            } else {
                                System.out.println("Unexpected member type: " + value.getClass().getName());
                                logger.severe("Unexpected member type: " + value.getClass().getName());
                            }
                        }
                    }
                }
            } else {
                System.out.println("Multicast group '" + groupName + "' not found.");
                logger.severe("Multicast group '" + groupName + "' not found.");
            }
        } catch (FIPAException e) {
            e.printStackTrace();
        }
        return members;
    }

    protected void initiateUNICAST(String receiverLocalName, String dataMessage) {
        int receiverNodeAgentID;

        if (receiverLocalName.equals("MasterAgent")) {
            receiverNodeAgentID = num_agents + 1; // MasterAgent ID
        } else {
            // Extract the numeric part of the NodeAgent's local name
            receiverNodeAgentID = Integer.parseInt(receiverLocalName.replaceAll("\\D+", ""));
        }

        int senderId = nodeAgentId;
        
        // Find the shortest path from the sender to the receiver
        List<Integer> shortestPath = findShortestPath1(senderId, receiverNodeAgentID);
        System.out.println(getLocalName() + " SHORT: " + shortestPath);
        logger.info(getLocalName() + " SHORT: " + shortestPath);

        if (shortestPath != null) {
            try {
                // Format the message with path and timestamp
                String formattedMessage = dataMessage + "; PATH: " + shortestPath.toString() + "; TIME: " + getCurrentTimestamp();

                // Pass the formatted message to propagateMessage() without HMAC generation
                propagateMessage(formattedMessage, getLocalName());
            } catch (Exception e) {
                // Handle the exception (e.g., log it)
                System.err.println("Error during message formatting: " + e.getMessage());
                logger.severe("Error during message formatting: " + e.getMessage());
                e.printStackTrace();
            }
        } else {
            System.out.println("No path found from NodeAgent" + senderId + " to " + receiverLocalName);
            logger.severe("No path found from NodeAgent" + senderId + " to " + receiverLocalName);
        }
    }

    // private String encryptMessage(String message, String receiverLocalName)
    // throws Exception {
    // // Retrieve the symmetric key and HMAC key for the receiver
    // SecretKey encryptionKey = symmetricKeys.get(receiverLocalName);
    // String hmacKey = hmacKeys.get(receiverLocalName);
    //
    // if (encryptionKey == null || hmacKey == null) {
    // throw new IllegalArgumentException("No symmetric key or HMAC key found for
    // receiver: " + receiverLocalName);
    // }
    //
    // // Encrypt the data using the symmetric key
    // String encryptedData = encryptMessage(message, encryptionKey);
    //
    // // Generate HMAC for the encrypted data
    // String hmac = generateHMAC(encryptedData, hmacKey);
    //
    // // Combine encrypted data and HMAC
    // return encryptedData + ":" + hmac;
    // }
    //
    //
    //
    // private String encryptMessage(String message, SecretKey encryptionKey) {
    // try {
    // Cipher cipher = Cipher.getInstance("AES");
    // cipher.init(Cipher.ENCRYPT_MODE, encryptionKey);
    // byte[] encryptedBytes = cipher.doFinal(message.getBytes());
    // return Base64.getEncoder().encodeToString(encryptedBytes);
    // } catch (Exception e) {
    // e.printStackTrace();
    // }
    // return null;
    // }

    private String encryptAndHMAC(String message, String receiverLocalName) throws Exception {
        // Retrieve the symmetric key and HMAC key for the receiver
        System.out.println(getLocalName() + " [ENCRYPT 0]: " + message + " " + receiverLocalName);
        logger.info(getLocalName() + " [ENCRYPT 0]: " + message + " " + receiverLocalName);

        SecretKey encryptionKey = symmetricKeys.get(receiverLocalName);
        String hmacKey = hmacKeys.get(receiverLocalName);

        System.out.println(getLocalName() + " [ENCRYPT 1]: " + encryptionKey + " " + symmetricKeys);
        logger.info(getLocalName() + " [ENCRYPT 1]: " + encryptionKey + " " + symmetricKeys);
        System.out.println(getLocalName() + " [ENCRYPT 2]: " + hmacKey + " " + hmacKeys);
        logger.info(getLocalName() + " [ENCRYPT 2]: " + hmacKey + " " + hmacKeys);

        if (encryptionKey == null || hmacKey == null) {
        	logger.severe("No symmetric key or HMAC key found for receiver: " + receiverLocalName);
            throw new IllegalArgumentException("No symmetric key or HMAC key found for receiver: " + receiverLocalName);
        }

        // Encrypt the message using the generateEncryption method
        String encryptedData = generateEncryption(message, encryptionKey);

        // Generate HMAC for the encrypted data using the generateHMAC method
        String hmac = generateHMAC(encryptedData, hmacKey);

        System.out.println(getLocalName() + " [ENCRYPT 3]: " + encryptedData);
        logger.info(getLocalName() + " [ENCRYPT 3]: " + encryptedData);
        System.out.println(getLocalName() + " [ENCRYPT 4]: " + hmac);
        logger.info(getLocalName() + " [ENCRYPT 4]: " + hmac);

        // Combine encrypted data and HMAC
        return encryptedData + "; HMAC:" + hmac;
    }
    
    private String generateEncryption(String message, SecretKey encryptionKey) throws Exception {
    	
    	System.out.println("GEN(" + getLocalName() + ")0: " + message);
    	logger.info("GEN(" + getLocalName() + ")0: " + message);
    	System.out.println("GEN(" + getLocalName() + ")1: " + encryptionKey);
    	logger.info("GEN(" + getLocalName() + ")1: " + encryptionKey);
        // Initialize the cipher for encryption using AES
        Cipher cipher = Cipher.getInstance("AES");
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey);

        // Encrypt the message
        byte[] encryptedBytes = cipher.doFinal(message.getBytes());

        // Convert the encrypted bytes to a Base64 encoded string
        System.out.println("GEN(" + getLocalName() + ")2: " + Base64.getEncoder().encodeToString(encryptedBytes));
        logger.info("GEN(" + getLocalName() + ")2: " + Base64.getEncoder().encodeToString(encryptedBytes));
        return Base64.getEncoder().encodeToString(encryptedBytes);
    }

    private String generateHMAC(String data, String key) throws Exception {
    	
    	System.out.println("GHMAC(" + getLocalName() + "): " + data);
    	logger.info("GHMAC(" + getLocalName() + "): " + data);
    		
        Mac mac = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKeySpec = new SecretKeySpec(key.getBytes(), "HmacSHA256");
        mac.init(secretKeySpec);
        byte[] hmacBytes = mac.doFinal(data.getBytes());
        return Base64.getEncoder().encodeToString(hmacBytes);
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
            logger.info("No node-specific data for current node ID " + nodeAgentId);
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
            String messageContent = "IPMSG:Hello from node " + nodeAgentId + ";GOAL: " + goal + "; PATH: "
                    + updatedNodeSpecificData.toString();

            // Create and send the ACL message
            ACLMessage message = new ACLMessage(ACLMessage.PROPAGATE);
            message.setContent(messageContent);
            message.addReceiver(new AID("NodeAgent" + toNode, AID.ISLOCALNAME));
            send(message);

            System.out.println("Sent message to NodeAgent" + toNode + ": " + messageContent);
            logger.info("Sent message to NodeAgent" + toNode + ": " + messageContent);
        }
    }

    private void printMulticastPath(int sourceNode, List<Integer> multicastNodes, Map<Integer, List<Integer>> paths) {
        System.out.println("\nSource Node: " + sourceNode);
        logger.info("\nSource Node: " + sourceNode);
        System.out.println("Multicast Nodes: " + multicastNodes);
        logger.info("Multicast Nodes: " + multicastNodes);

        System.out.println("Multicast Paths:");
        logger.info("Multicast Paths:");
        for (Map.Entry<Integer, List<Integer>> entry : paths.entrySet()) {
            int targetNode = entry.getKey();
            List<Integer> path = entry.getValue();
            System.out.println("Path to node " + targetNode + ": " + path.stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining(" -> ")));
            logger.info("Path to node " + targetNode + ": " + path.stream()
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
        logger.info("Node-specific Data (Message):");
        System.out.println(nodeSpecificData + "\n");
        logger.info(nodeSpecificData + "\n");

        return nodeSpecificData;
    }

    private List<Integer> findShortestPath1(int start, int end) {
        // Build adjacency list using edgeList
        Map<Integer, List<Integer>> adjacencyList = new HashMap<>();
        for (Edge edge : edgeList) {
            adjacencyList.computeIfAbsent(edge.from, k -> new ArrayList<>()).add(edge.to);
            // Only add the edge in one direction (from -> to) for a directed graph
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

    private void propagateMessage(String messageContent, String senderName) {
        System.out.println(getLocalName() + " PROP: " + senderName);

        // Extract the path from the messageContent
        int pathIndex = messageContent.indexOf("; PATH:");
        int timeIndex = messageContent.indexOf("; TIME:");

        if (pathIndex == -1 || timeIndex == -1) {
            System.out.println("Invalid message format. Missing '; PATH:' or '; TIME:'");
            logger.severe("Invalid message format. Missing '; PATH:' or '; TIME:'");
            return;
        }

        // Extract the path string between "; PATH:" and "; TIME:"
        String pathStr = messageContent.substring(pathIndex + "; PATH:".length(), timeIndex).trim();
        System.out.println(getLocalName() + " Extracted Path: " + pathStr + " sender: " + senderName);
        logger.info(getLocalName() + " Extracted Path: " + pathStr + " sender: " + senderName);

        // Parse path into List<Integer>
        List<Integer> path;
        if (pathStr.equals("[]")) {
            path = new ArrayList<>();
        } else {
            String[] pathParts = pathStr.substring(1, pathStr.length() - 1).split(", ");
            path = Arrays.stream(pathParts)
                    .filter(part -> !part.isEmpty()) // Filter out empty strings
                    .map(Integer::parseInt)
                    .collect(Collectors.toList());
        }

        if (path == null || path.isEmpty()) {
            // This means the current agent is the final destination
            System.out.println(getLocalName() + " Destination Reached: " + path);
            logger.info(getLocalName() + " Destination Reached: " + path);
            return;
        }

        int nextNode = path.remove(0); // Get and remove the first node in the path
        String nextNodeLocalName;

        if (nextNode == num_agents + 1) { // Check if the next node corresponds to the MasterAgent
            nextNodeLocalName = "MasterAgent";
        } else {
            nextNodeLocalName = "NodeAgent" + nextNode;
        }

        System.out.println("LPATH " + getLocalName() + " from " + senderName + " to " + nextNodeLocalName + " : " + path.toString());

        try {
            // Retrieve the symmetric key for the sender
            SecretKey encryptionKey = symmetricKeys.get(nextNodeLocalName);
            if (encryptionKey == null) {
                logger.info("No symmetric key found for sender: " + nextNodeLocalName);
                throw new IllegalArgumentException("No symmetric key found for sender: " + nextNodeLocalName);
            }

         // Replace the old path in the message with the updated path
            String updatedMessageContent = messageContent.replaceFirst("; PATH: " + pathStr, "; PATH: " + path.toString());

            // Update the timestamp in the updated message and re-encrypt it
            System.out.println(getLocalName() + " [PROPAGATE 0]: \n" + updatedMessageContent);
            logger.info(getLocalName() + " [PROPAGATE 0]: \n" + updatedMessageContent);
            Map.Entry<String, String> updatedMessageAndTimestamp = updateTimestampInMessage(updatedMessageContent, encryptionKey);
            String updatedMessage = updatedMessageAndTimestamp.getKey();
            String updatedTimestamp = updatedMessageAndTimestamp.getValue();
            System.out.println(getLocalName() + " [PROPAGATE 1]: " + updatedMessage);
            logger.info(getLocalName() + " [PROPAGATE 1]: " + updatedMessage);

            // Prepare and send the ACL message
            ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
            System.out.println(getLocalName() + " PATH: " + path + " " + nextNode + " sender: " + senderName + " messageContent: " + updatedMessage);
            logger.info(getLocalName() + " PATH: " + path + " " + nextNode + " SENDER: " + senderName);

            if (nextNodeLocalName.equals("MasterAgent")) { // If nextNode is MasterAgent, perform MasterAgent-specific operations
                AID recNode = new AID("MasterAgent", AID.ISLOCALNAME);
                msg.addReceiver(recNode);
                msg.setContent("DataMSG: " + updatedMessage);
                System.out.println(getLocalName() + " forwards updated message to MasterAgent, previously from " + senderName + " : " + msg);
                logger.info(getAID().getLocalName() + " forwards updated message to MasterAgent: " + msg);
            } else {
                AID recNode = new AID(nextNodeLocalName, AID.ISLOCALNAME);
                msg.addReceiver(recNode);
                msg.setContent("VALUE: " + updatedMessage);
                System.out.println(getLocalName() + " [PROPAGATE 2] message to " + nextNodeLocalName +" previously from " + senderName + " tpath: " + path + " : " + "VALUE:" + updatedMessage + "; SPATH:" + path.toString());
                logger.info("[PROPAGATE 2]: " + "VALUE:" + updatedMessage + "; PATH:" + path.toString());
                System.out.println(getAID().getLocalName() + " forwards updated message to " + nextNodeLocalName + " , previously from " + senderName + " next: " + nextNodeLocalName + " : " + msg);
                logger.info(getAID().getLocalName() + " forwards updated message to " + nextNodeLocalName + ": " + msg);
            }

            send(msg);

            // Only call communicateToWebsocket if encryptionKey is not null
            if (encryptionKey != null) {
                String encryptedMessage = updatedMessage.replaceFirst("; HMAC: [^;]*", ""); // Remove HMAC value from the message
                // Prepare the WebSocket message format
                String encryptedMessageFormat = "VALUE: " + encryptedMessage + "; PATH: " + path.toString();

                communicateToWebsocket(nextNodeLocalName, "VALUE", encryptedMessageFormat, getLocalName(), updatedTimestamp, "Communication");
                System.out.println("PROP WEB 1(" + getLocalName() + "): " + getLocalName() + " sent WebSocket message to " + nextNodeLocalName + "; PATH: " + path.toString() + "  W: " + encryptedMessage);
                logger.info("PROP WEB 1(" + getLocalName() + "): " + getLocalName() + " sent WebSocket message to " + nextNodeLocalName + "; PATH: " + path.toString() + "  W: " + encryptedMessage);
            }

        } catch (Exception e) {
            e.printStackTrace();
            System.out.println("Error updating timestamp and propagating message: " + e.getMessage());
            logger.severe("Error updating timestamp and propagating message: " + e.getMessage());
        }
    }

    private void handleGraphMessage(String content) {
        // Split the content into its different parts
        String[] parts = content.split(";");

        // Extract and parse the graph details
        String graphContent = parts[0].substring("GRAPH:".length());
        parseGraphDetails(graphContent);

        // Extract and parse the bus details
        String busDetailsPart = parts[1].substring("BUS_DETAILS:".length());
        parseBusDetails(busDetailsPart);

        // Extract and store the Transformer Multicast group name
        transformerMulticast = parts[2].substring("TRANSFORMER_MULTICAST:".length());

        // Output for debugging
        System.out.println(getAID().getName() + " received graph details and found neighbors: " + neighbors);
        logger.info(getAID().getName() + " received graph details and found neighbors: " + neighbors);
        System.out.println(getAID().getName() + " received bus details: " + busDetailsPart);
        logger.info(getAID().getName() + " received bus details: " + busDetailsPart);
        System.out.println(getAID().getName() + " received Transformer Multicast Group: " + transformerMulticast);
        logger.info(getAID().getName() + " received Transformer Multicast Group: " + transformerMulticast);

//        if ("NodeAgent4".equals(getLocalName())) {
//            triggerRelayTrip("SLG", "Line.Line4_5"); // Replace "SLG" with your desired command
//        }
    }

    private void parseBusDetails(String busContent) {
        // Initialize map to store bus details
        busDetailsMap = new HashMap<>();

        // Split the bus details based on "Bus "
        String[] busEntries = busContent.split("Bus ");

        for (String entry : busEntries) {
            if (entry.startsWith(getLocalName().replace("NodeAgent", "Bus"))) {
                // Extract details for this specific bus
                String busDetails = "Bus " + entry.trim();

                // Parse the details for the bus
                String[] details = busDetails.split("Details:");
                if (details.length > 1) {
                    String detailsContent = details[1].trim();

                    // Extract connected buses, lines, transformers, generators, capacitors,
                    // reactors, powerSources, and loads
                    connectedBuses = extractDetails(detailsContent, "Connected Buses");
                    lines = extractDetails(detailsContent, "Lines");
                    transformers = extractDetails(detailsContent, "Transformers");
                    generators = extractDetails(detailsContent, "Generators");
                    capacitors = extractDetails(detailsContent, "Capacitors");
                    reactors = extractDetails(detailsContent, "Reactors");
                    powerSources = extractDetails(detailsContent, "PowerSources");
                    loads = extractDetails(detailsContent, "Loads");

                    // Store the extracted details in organized variables
                    busDetailsMap.put("ConnectedBuses", connectedBuses);
                    busDetailsMap.put("Lines", lines);
                    busDetailsMap.put("Transformers", transformers);
                    busDetailsMap.put("Generators", generators);
                    busDetailsMap.put("Capacitors", capacitors);
                    busDetailsMap.put("Reactors", reactors);
                    busDetailsMap.put("PowerSources", powerSources);
                    busDetailsMap.put("Loads", loads);

                    // System.out.println("CONNECTED OBJECTS: " + busDetailsMap);
                    // Output for debugging
                    // System.out.println(getAID().getName() + " details for bus: " +
                    // getLocalName());
                    // System.out.println("Connected Buses: " + connectedBuses);
                    // System.out.println("Lines: " + lines);
                    // System.out.println("Transformers: " + transformers);
                    // System.out.println("Generators: " + generators);
                    // System.out.println("Capacitors: " + capacitors);
                    // System.out.println("Reactors: " + reactors);
                    // System.out.println("Power Sources: " + sources);
                    // System.out.println("Loads: " + loads);
                }
                break;
            }
        }
    }

    // Helper method to extract specific details from the content
    private List<String> extractDetails(String content, String detailType) {
        List<String> detailsList = new ArrayList<>();
        String searchPattern = "[" + detailType + ":";
        int startIndex = content.indexOf(searchPattern);
        if (startIndex != -1) {
            startIndex += searchPattern.length();
            int endIndex = content.indexOf("]", startIndex);
            if (endIndex != -1) {
                String detailsString = content.substring(startIndex, endIndex).trim();
                if (!detailsString.isEmpty()) {
                    String[] detailsArray = detailsString.split(",\\s*");
                    for (String detail : detailsArray) {
                        detailsList.add(detail.trim());
                    }
                }
            }
        }
        return detailsList;
    }

//    public void triggerRelayTrip(String fault, String faultObject) {
//
//        try {
//            Thread.sleep(3000); // 1000 milliseconds = 1 second
//        } catch (InterruptedException e) {
//            e.printStackTrace();
//        }
//
//        // tripRelay(fault, faultObject); // Send WebSocket request to trip this node’s
//        // relay
//        notifyConnectedNodes(fault, faultObject); // Notify all connected nodes to trip their relays
//    }
    
 // Method to trigger the relay operation based on the type of fault and other parameters
    protected void triggerResolve(String unstableType, boolean tripRelay, String faultType, String faultObject, String timestamp) {
        // Check if the UnstableType is "ResolveFault"
        if ("ResolveFault".equals(unstableType)) {
            // If tripRelay is true, send a trip relay WebSocket message
            if (tripRelay) {
                if (cassandraClient != null && cassandraClient.isOpen()) {
                    // Prepare JSON object for the WebSocket message
                    JSONObject jsonMessage = new JSONObject();
                    jsonMessage.put("requestType", unstableType);
                    jsonMessage.put("FaultType", faultType);
                    jsonMessage.put("FaultObject", faultObject);
                    jsonMessage.put("Source", "Bus" + nodeAgentId);
                    jsonMessage.put("timestamp", timestamp); // Add timestamp to the message

                    // Convert JSON object to string
                    String webSocketMessage = jsonMessage.toString();

                    // Send WebSocket message
                    cassandraClient.send(webSocketMessage);
                    System.out.println("Sent WebSocket message: " + webSocketMessage);
                    logger.info("Sent WebSocket message: " + webSocketMessage);

                    // Prepare and send the ACL message
                    ACLMessage aclMessage = new ACLMessage(ACLMessage.INFORM);
                    aclMessage.addReceiver(new AID("MasterAgent", AID.ISLOCALNAME));
                    String aclMessageContent = String.format("RESOLVE: FAULT_TYPE: %s; FAULT_OBJECT: %s; TIME: %s",
                            faultType, faultObject, timestamp);
                    aclMessage.setContent(aclMessageContent);
                    send(aclMessage);
                    System.out.println("Sent ACL message: " + aclMessageContent);
                    logger.info("Sent ACL message: " + aclMessageContent);
                } else {
                    System.out.println("WebSocket client not connected.");
                    logger.severe("WebSocket client not connected.");
                }
            } 
            // If tripRelay is false, notify connected nodes
            notifyConnectedNodes(faultType, faultObject);
        } 
        // Handle the case where UnstableType is "None"
        else if ("None".equals(unstableType)) {
            if (cassandraClient != null && cassandraClient.isOpen()) {
                // Prepare JSON object for the WebSocket message
                JSONObject jsonMessage = new JSONObject();
                jsonMessage.put("requestType", "ResolveFault");
                jsonMessage.put("unstableType", "None");
                jsonMessage.put("Source", getLocalName());
                jsonMessage.put("timestamp", timestamp); // Add timestamp to the message

                // Convert JSON object to string
                String webSocketMessage = jsonMessage.toString();

                // Send WebSocket message
                cassandraClient.send(webSocketMessage);
                System.out.println("Sent WebSocket message: " + webSocketMessage);
                logger.info("Sent WebSocket message: " + webSocketMessage);

                // Prepare and send the ACL message
                ACLMessage aclMessage = new ACLMessage(ACLMessage.INFORM);
                aclMessage.addReceiver(new AID("MasterAgent", AID.ISLOCALNAME));
                String aclMessageContent = String.format("RESOLVE: FAULT_TYPE: %s; FAULT_OBJECT: %s; TIME: %s",
                        faultType, faultObject, timestamp);
                aclMessage.setContent(aclMessageContent);
                send(aclMessage);
                System.out.println("Sent ACL message: " + aclMessageContent);
                logger.info("Sent ACL message: " + aclMessageContent);
            } else {
                System.out.println("WebSocket client not connected.");
                logger.severe("WebSocket client not connected.");
            }
        }
    }
    
    protected void triggerFault(String faultType, String faultObject, String timestamp) {
        // Check if the WebSocket client is connected
        if (cassandraClient != null && cassandraClient.isOpen()) {
            // Prepare JSON object for the WebSocket message
            JSONObject jsonMessage = new JSONObject();
            jsonMessage.put("requestType", "TriggerFault");
            jsonMessage.put("FaultType", faultType);  // From parameter
            jsonMessage.put("FaultObject", faultObject);  // From parameter
            jsonMessage.put("Source", getLocalName());  // Use getLocalName() for source
            jsonMessage.put("timestamp", timestamp);  // From parameter

            // Convert JSON object to string
            String webSocketMessage = jsonMessage.toString();

            // Send WebSocket message
            cassandraClient.send(webSocketMessage);
            System.out.println("Sent WebSocket message: " + webSocketMessage);
            logger.info("Sent WebSocket message: " + webSocketMessage);
        } else {
            System.out.println("WebSocket client not connected.");
            logger.severe("WebSocket client not connected.");
        }
    }



//    private void tripRelay(String faultType, String faultObject) {
//        if (cassandraClient != null && cassandraClient.isOpen()) {
//            // Prepare JSON object for the WebSocket message
//            JSONObject jsonMessage = new JSONObject();
//            jsonMessage.put("requestType", "Fault");
//            jsonMessage.put("tripRelay", true);
//            jsonMessage.put("faultType", faultType);
//            jsonMessage.put("faultObject", faultObject);
//            jsonMessage.put("Source", "Bus" + nodeAgentId);
//
//            // Convert JSON object to string
//            String webSocketMessage = jsonMessage.toString();
//
//            // Send WebSocket message
//            cassandraClient.send(webSocketMessage);
//            System.out.println("Sent WebSocket message: " + webSocketMessage);
//        } else {
//            System.out.println("WebSocket client not connected.");
//        }
//    }

    private void notifyConnectedNodes(String faultType, String faultObject) {
        // Extract the connected buses
        List<String> connectedBuses = busDetailsMap.get("ConnectedBuses");
        System.out.println("BUSES(" + getLocalName() + "): " + connectedBuses);
        logger.info("BUSES(" + getLocalName() + "): " + connectedBuses);

        if (connectedBuses != null && !connectedBuses.isEmpty()) {
            for (String bus : connectedBuses) {
                // Determine the node agent name corresponding to the bus
                String nodeName = "NodeAgent" + bus.replace("Bus", "");

                // Create and send a message to the connected node agent
                ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
                msg.addReceiver(new AID(nodeName, AID.ISLOCALNAME));

                // Prepare the message content
                String messageContent = "requestType=NearbyFault;FaultType=" + faultType + ";FaultObject=" + faultObject
                        + ";Source=Bus" + getLocalName().replace("NodeAgent", "");
                msg.setContent(messageContent);

                // Send the message
                send(msg);

                // Output for debugging
                System.out.println("Sent notification to: " + nodeName);
                logger.info("Sent notification to: " + nodeName);
            }
        } else {
            System.out.println("No connected buses found.");
            logger.severe("No connected buses found.");
        }
    }

    // private void sendMessageToNodeAgent(String nodeName, String message) {
    // ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
    // msg.addReceiver(new AID(nodeName, AID.ISLOCALNAME));
    // msg.setContent(message);
    // send(msg);
    // }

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
                    // Populate the seq_num map with neighbors and initial sequence number of 0
                    if (edge.to == num_agents + 1) {
                        seq_num.put("MasterAgent", 0);
                    } else {
                        seq_num.put("NodeAgent" + edge.to, 0);
                    }
                }
            } else if (edge.to == nodeAgentId) {
                if (!neighbors.contains(edge.from) && edge.from != nodeAgentId) {
                    // Populate the seq_num map with neighbors and initial sequence number of 0
                    if (edge.from == num_agents + 1) {
                        seq_num.put("MasterAgent", 0);
                    } else {
                        seq_num.put("NodeAgent" + edge.from, 0);
                    }
                }
            }
        }
        // Add itself to the seq_num map with an initial sequence number of 0
        seq_num.put(getLocalName(), 0);
    }

    private void handleSubAgentCoordinatesMessage(String content) {
        String[] parts = content.substring("SUB:".length()).split(",");
        String subAgentName = parts[0];
        double subX = Double.parseDouble(parts[1]);
        double subY = Double.parseDouble(parts[2]);
        System.out.println(subAgentName + " is active at: (" + subX + ", " + subY + ")");
    }

    private void forwardMessageToNeighbors(ACLMessage receivedMsg) {
    	// Parse the public key and HMAC value from the received message content
        String content = receivedMsg.getContent();
        String publicKey = null;
        String hmacValue = null;

        // Extract public key and HMAC from the message content
        String[] parts = content.split("; ");
        for (String part : parts) {
            if (part.startsWith("PUBLIC KEY:")) {
                publicKey = part.substring("PUBLIC KEY:".length()).trim();
            } else if (part.startsWith("HMAC:")) {
                hmacValue = part.substring("HMAC:".length()).trim();
            }
        }

        if (publicKey == null || hmacValue == null) {
            System.out.println("Invalid message format. Missing PUBLIC KEY or HMAC.");
            logger.severe("Invalid message format. Missing PUBLIC KEY or HMAC.");
            return;
        }

        // Remove the HMAC part from the message content for updateTimestampInMessage
        String messageContentWithoutHMAC = content.replaceFirst("; HMAC: [^;]*", "").trim();

        for (int neighbor : neighbors) {
            ACLMessage msg = new ACLMessage(ACLMessage.PROPAGATE);
            System.out.println("FOR 1(" + getLocalName() + "): " + receivedMsg);
            
            System.out.println("FOR 2(" + getLocalName() + "): " + messageContentWithoutHMAC);

            // Update the TIME in the message content and get the updated timestamp
            Map.Entry<String, String> updatedContentAndTimestamp = updateTimestampInMessage(
                messageContentWithoutHMAC, null);  // Pass the publicKey and hmacValue, and set encryptionKey to null
            String updatedContent = updatedContentAndTimestamp.getKey();
            String updatedTimestamp = updatedContentAndTimestamp.getValue();

            msg.setContent(updatedContent);
            System.out.println("FOR 3(" + getLocalName() + "): " + updatedContent);
            logger.info("FOR 3(" + getLocalName() + "): " + updatedContent);

            // Remove the "TIME: " and "HMAC: " fields from the message content for WebSocket communication
            String contentForWebSocket = updatedContent.replaceFirst("; TIME: [^;]*", "")
                    .replaceFirst("; HMAC: [^;]*", "").trim();
            System.out.println("SEQ3(" + getLocalName() + "): " + seq_num);
            logger.info("SEQ3(" + getLocalName() + "): " + seq_num);

            // Check if the neighbor is the MasterAgent
            if (neighbor == num_agents + 1) {
                // Send the message to MasterAgent
                AID masterAgent = new AID("MasterAgent", AID.ISLOCALNAME);
                msg.addReceiver(masterAgent);
                send(msg);
                System.out.println(getLocalName() + " sent message to MasterAgent" + " A: " + msg);
                logger.info(getLocalName() + " sent message to MasterAgent" + " A: " + msg);

                // Call communicateToWebsocket() for MasterAgent
                communicateToWebsocket("MasterAgent", "ENCRYPTION", contentForWebSocket, getLocalName(),
                        updatedTimestamp, "Communication");
                System.out.println("FOR WEB 1(" + getLocalName() + "): " + getLocalName() + " to NodeAgent" + neighbor + " W: "
                        + contentForWebSocket);
                logger.info("FOR WEB 1(" + getLocalName() + "): " + getLocalName() + " to NodeAgent" + neighbor + " W: "
                        + contentForWebSocket);
            } else {
                // Send the message to the respective NodeAgent
                AID recNode = new AID("NodeAgent" + neighbor, AID.ISLOCALNAME);
                msg.addReceiver(recNode);
                send(msg);
                System.out.println(getLocalName() + " sent message to NodeAgent" + neighbor + " A: " + msg);
                logger.info(getLocalName() + " sent message to NodeAgent" + neighbor + " A: " + msg);

                // Call communicateToWebsocket() for NodeAgent
                communicateToWebsocket("NodeAgent" + neighbor, "ENCRYPTION", contentForWebSocket, getLocalName(),
                        updatedTimestamp, "Communication");
                System.out.println("FOR WEB 1(" + getLocalName() + "): " + getLocalName() + " to NodeAgent" + neighbor + " W: "
                        + contentForWebSocket);
                logger.info("FOR WEB 1(" + getLocalName() + "): " + getLocalName() + " to NodeAgent" + neighbor + " W: "
                        + contentForWebSocket);
            }
        }
    }
    
    private Map.Entry<String, String> updateTimestampInMessage(String originalMessage, SecretKey encryptionKey) {
        try {
            System.out.println("UP 1(" + getLocalName() + "): " + originalMessage);
            logger.info("UP 1(" + getLocalName() + "): " + originalMessage);
            System.out.println("UP 3(" + getLocalName() + "): " + encryptionKey);
            logger.info("UP 3(" + getLocalName() + "): " + encryptionKey);

            // Initialize the updated message with the original message
            String updatedMessage = originalMessage;

            // Get the current timestamp
            String newTimestamp = getCurrentTimestamp();
            System.out.println("New Time(" + getLocalName() + "): " + newTimestamp);
            logger.info("New Time(" + getLocalName() + "): " + newTimestamp);

            // Update or append the TIME field
            if (updatedMessage.contains("; TIME:")) {
                updatedMessage = updatedMessage.replaceFirst("; TIME: [^;]*", "; TIME: " + newTimestamp);
            } else {
                updatedMessage += "; TIME: " + newTimestamp;
                System.out.println("WARNING (" + getLocalName() + "): Timestamp field was missing. New TIME field added.");
                logger.warning("WARNING: Timestamp field was missing. New TIME field added at " + newTimestamp);
            }

            System.out.println("UP 4(" + getLocalName() + "): " + updatedMessage);
            logger.info("UP 4(" + getLocalName() + "): " + updatedMessage);

            // Encrypt the updated message if an encryption key is provided
            String finalMessage;
            String newHMAC;
            if (encryptionKey != null) {
                finalMessage = generateEncryption(updatedMessage, encryptionKey);
                System.out.println("UP 5(" + getLocalName() + "): " + finalMessage);
                logger.info("UP 5(" + getLocalName() + "): " + finalMessage);

                // Determine the sender name based on the encryption key
                String senderName = symmetricKeys.entrySet().stream()
                        .filter(entry -> encryptionKey.equals(entry.getValue()))
                        .map(Map.Entry::getKey)
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException("Sender name not found for the provided encryption key"));
                String hmacKey = hmacKeys.get(senderName);
                newHMAC = generateHMAC(finalMessage, hmacKey);
            } else {
                finalMessage = updatedMessage;
                newHMAC = generateHash(finalMessage); // Call generateHash() when encryptionKey is null
            }

            // Format the final message to include the recalculated HMAC value
            finalMessage += "; HMAC: " + newHMAC;

            // Return both the final formatted message and the updated timestamp
            return new AbstractMap.SimpleEntry<>(finalMessage, newTimestamp);

        } catch (Exception e) {
            e.printStackTrace();
            return new AbstractMap.SimpleEntry<>(originalMessage, getCurrentTimestamp());
        }
    }

    // private void sendAcknowledgement(ACLMessage originalMsg) {
    // ACLMessage ack = new ACLMessage(ACLMessage.INFORM);
    // ack.addReceiver(new AID("MasterAgent", AID.ISLOCALNAME));
    // ack.setContent("ACK:" + getAID().getLocalName());
    // send(ack);
    // }

    protected void takeDown() {
        // System.out.println("Node Agent " + getAID().getName() + " is shutting
        // down.");
        if (cassandraClient != null && cassandraClient.isOpen()) {
        	cassandraClient.close();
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
