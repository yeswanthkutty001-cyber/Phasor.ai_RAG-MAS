package demo;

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
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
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

import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.stage.Stage;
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
    private Object parent;
    protected WebSocketJavaClient cassandraClient;
    protected WebSocketJavaClient HMIClient;
    private Map<String, Boolean> nodeStatus = new HashMap<>();
    private Map<String, Object> vertexObjects = new HashMap<>();
    protected Map<String, Object> containerObjects = new HashMap<>();
    private String dssFilePath = "C:/Users/LntEle27/Desktop/L&T Substation Stats Dashboard/L&T Substation Stats Dashboard/Simulation/i9.dss";
    private static Map<String, BusDetails> busConnections = new HashMap<>();
    private String transformerGroupName = "None";  // Initialize with "None"
    private Map<String, Integer> seq_num = new HashMap<>();
    private List<Integer> masterAgentNeighbors = new ArrayList<>();
    protected static int num_agents = 4;
    private int MasterAgentID = num_agents + 1;
    
    private PublicKey publicKey;
    private PrivateKey privateKey;
    private Map<String, SecretKey> symmetricKeys = new HashMap<>();
    private Map<String, String> hmacKeys = new HashMap<>();
    
    protected VisualizationApp visualizationApp;
    protected String fault_added = "None";
    protected String fault_type = "None";
    protected String fault_object = "None";
    protected String fault_time = "None";
    protected static boolean control_pause = false;
    
    
 // Mapping of unstable causes to multicast group names
    private static final Map<String, String> unstableCauseToGroupMap = Map.of(
        "Over-Voltage", "TransformerMulticast",
        "Under-Voltage", "TransformerMulticast",
        "Over-Frequency", "GeneratorMulticastGroup",
        "Under-Frequency", "GeneratorMulticastGroup",
        "Over-Load", "CapacitorMulticastGroup",
        "Under-Load", "CapacitorMulticastGroup",
        "Reactive-Over-Load", "ReactorMulticastGroup",
        "Reactive-Under-Load", "ReactorMulticastGroup"
    );
    
    protected static final Logger logger = Logger.getLogger(MasterAgent.class.getName());
    protected static final String clientIP = "localhost";
    protected static final int basePort = 8765;
    public static final String logFilePath = "C:/Users/LntEle27/Desktop/L&T Substation Stats Dashboard/L&T Substation Stats Dashboard/Simulation/Logs/Agents_log";

    static {
        try {
            
            // Create a file handler that writes to a specific file
            FileHandler fileHandler = new FileHandler(logFilePath, false);
            
            // Set the log format to a simple text format
            SimpleFormatter formatter = new SimpleFormatter();
            fileHandler.setFormatter(formatter);
            
            // Add the file handler to the logger
            logger.addHandler(fileHandler);
            
            // Optionally, disable logging to the console
            logger.setUseParentHandlers(false);
            
            // Clear any existing log files before starting
            fileHandler.setLevel(Level.ALL);
            fileHandler.setFormatter(new SimpleFormatter());

            // Set the log level (can be adjusted depending on your needs)
            logger.setLevel(Level.ALL);

            // Clear previous log file content
            fileHandler.setFormatter(new SimpleFormatter() {
                @Override
                public synchronized String format(LogRecord lr) {
                    return "";
                }
            });
            fileHandler.publish(new LogRecord(Level.INFO, "")); // Writing an empty string to clear the file

            // Set the formatter back to SimpleFormatter after clearing
            fileHandler.setFormatter(formatter);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Failed to initialize logger", e);
        }
    }

    @Override
    protected void setup() {
    	
    	
        System.out.println("Master Agent " + getAID().getName() + " is ready.");
        logger.info("Master Agent " + getAID().getName() + " is ready.");
        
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


         // Add MasterAgent as a node with random coordinates
            nodeCoordinates.put(getAID().getLocalName(), new Coordinate(Math.random() * 10, Math.random() * 10)); // Random coordinates for MasterAgent

        } catch (Exception e) {
            e.printStackTrace();
        }

        // Add behavior to receive messages from NodeAgents
        addBehaviour(new ReceiveCoordinatesBehaviour());
        
        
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
            	
            	// At the end of findNeighbors
                String timestamp = getCurrentTimestamp();
                SequenceRequest("SequenceNumber", seq_num, timestamp, getLocalName());
                
                generateAsymmetricKeyPair();
                addBehaviour(new SendPublicKeyBehaviour()); // Call SendPublicKeyBehaviour after generating the key pair
            }
        });
//        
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
            logger.info("\n" + getLocalName() + ": Symmetric Keys:");
            for (Map.Entry<String, SecretKey> entry : symmetricKeys.entrySet()) {
                String nodeAgentID = entry.getKey();
                SecretKey key = entry.getValue();
                String encodedKey = Base64.getEncoder().encodeToString(key.getEncoded());
                System.out.println("SK  MasterAgent: " + nodeAgentID + " -> Symmetric Key: " + encodedKey);
                logger.info("SK  MasterAgent: " + nodeAgentID + " -> Symmetric Key: " + encodedKey);
            }
            System.out.println("Total Symmetric Keys stored: " + symmetricKeys.size());
            logger.info("Total Symmetric Keys stored: " + symmetricKeys.size());

            // Print stored HMAC Keys
            System.out.println(getLocalName() + ": HMAC Keys:");
            for (Map.Entry<String, String> entry : hmacKeys.entrySet()) {
                String nodeAgentID = entry.getKey();
                String key = entry.getValue();
                System.out.println("HK  MasterAgent: " + nodeAgentID + " -> HMAC Key: " + key);
            }
            System.out.println("Total HMAC Keys stored: " + hmacKeys.size());
            logger.info("Total HMAC Keys stored: " + hmacKeys.size());

        }
    }
    
    private class MasterSendMessageBehaviour extends TickerBehaviour {

        public MasterSendMessageBehaviour(Agent a, long period) {
            super(a, period);
        }

        @Override
        protected void onTick() {
            try {
                // Check if simulation is not paused
                if (!control_pause) {
                    // Prepare the request JSON object
                    JSONObject request = new JSONObject();
                    request.put("requestType", "Value"); // Request type for the MasterAgent
                    request.put("Source", "MasterAgent"); // Source as MasterAgent

                    // Send the request to the WebSocket server
                    cassandraClient.send(request.toString());

                    // Output for debugging
                    System.out.println("MasterAgent request sent: " + request.toString());
                    logger.info("MasterAgent request sent: " + request.toString());
                } else {
                    // Output for debugging when simulation is paused
                    System.out.println("Simulation paused. No request sent by MasterAgent.");
                    logger.info("Simulation paused. No request sent by MasterAgent.");
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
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
        	System.out.println("DECRYPT 0(" + getLocalName() + "): " + message);
        	logger.info("DECRYPT 0(" + getLocalName() + "): " + message);
            String[] parts = message.split("; HMAC: ");
            System.out.println("DECRYPT 1(" + getLocalName() + "): " + parts[0] + "\n" + parts[1]);
            logger.info("DECRYPT 1(" + getLocalName() + "): " + parts[0] + "\n" + parts[1]);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Invalid message format. Expected '; HMAC: '");
            }

            String encryptedData = parts[0].trim();
            String receivedHMAC = parts[1].trim();

            // Retrieve the HMAC key for the sender
            String hmacKey = hmacKeys.get(senderLocalName);
            if (hmacKey == null) {
                throw new IllegalArgumentException("No HMAC key found for sender: " + senderLocalName);
            }

            // Verify the HMAC
            String calculatedHMAC = generateHMAC(encryptedData, hmacKey);
            System.out.println("DECRYPT 2(" + getLocalName() +"): " + calculatedHMAC + " R: " + receivedHMAC);
            logger.info("DECRYPT 2(" + getLocalName() +"): " + calculatedHMAC + " R: " + receivedHMAC);
            
            if (!calculatedHMAC.equals(receivedHMAC)) {
                System.out.println("HMAC verification failed. Data integrity compromised.");
                logger.info("HMAC verification failed. Data integrity compromised.");
                return null;
            }
            System.out.println("HMAC Verification Passed.");
            logger.info("HMAC Verification Passed.");

            // Retrieve the symmetric key for the sender
            SecretKey symmetricKey = symmetricKeys.get(senderLocalName);
            if (symmetricKey == null) {
            	logger.log(Level.SEVERE, "No symmetric key found for sender: " + senderLocalName);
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
                logger.warning("WARNING: Data quality is false. Possible data reliability issues.");
            }

            return decryptedData;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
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
    
    private void initWebSocketClients() {
        try {
            // Connect to the Python-Cassandra server
            cassandraClient = new WebSocketJavaClient(
                new URI("ws://" + clientIP + ":" + basePort), MasterAgentID, this, "Cassandra");
            cassandraClient.connect();

            // Connect to the other laptop within the same LAN
            HMIClient = new WebSocketJavaClient(
                new URI("ws://" + clientIP + ":" + (basePort + 1)), MasterAgentID, this, "HMI");
            HMIClient.connect();

        } catch (URISyntaxException e) {
            e.printStackTrace();
        }
    }
    
    private void SequenceRequest(String requestType, Map<String, Integer> seq_num, String timestamp, String source) {
        // Prepare WebSocket request JSON object
        JSONObject webSocketRequest = new JSONObject();
        webSocketRequest.put("requestType", requestType);
        webSocketRequest.put("message", seq_num); // seq_num dictionary of the nodeAgent
        webSocketRequest.put("timestamp", timestamp);
        webSocketRequest.put("Source", source);

        // Log and send the WebSocket request
        System.out.println("WEBSOCKET(" + source + "): " + webSocketRequest.toString());
        logger.info("WEBSOCKET(" + source + "): " + webSocketRequest.toString());
        cassandraClient.send(webSocketRequest.toString());
        System.out.println(source + ": WebSocket Request Sent: " + webSocketRequest.toString());
        logger.info(source + ": WebSocket Request Sent: " + webSocketRequest.toString());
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
            logger.info("SEND 1: " + contentToHash);
            // Generate the hash for the entire content including the timestamp
            String hashValue = generateHash(contentToHash); // Generate hash using a common algorithm
            System.out.println("SEND 2: " + hashValue);
            logger.info("SEND 2: " + hashValue);
            // Construct the final ACL message content with the public key, timestamp, and hash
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

    protected String getCurrentTimestamp() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
        return sdf.format(new Date());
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
                            logger.info("MasterAgent received coordinates from " + subAgentName + ": (" + x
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

                } else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("VALUE:")) {
                    // Extract the encrypted message and HMAC from the content
                    System.out.println("VALUE MESSAGE RECEIVED " + getLocalName() + " FROM " + senderName);
                    
                    // Find the index where the HMAC part starts
                    int hmacIndex = content.indexOf("; HMAC:");
                    
                    // Ensure the index is valid
                    if (hmacIndex == -1) {
                        System.out.println("Invalid message format. Missing '; HMAC:'");
                        logger.severe("Invalid message format. Missing '; HMAC:'");
                        return;
                    }

                    // Extract the undecrypted data (without the HMAC part)
                    String undecryptedData = content.substring(0, hmacIndex).trim();

                    // Call decryptMessage to handle decryption and HMAC verification internally
                    String decryptedData = decryptMessage(content, senderName);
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

                        // Reconstruct the undecryptedData with the updated path
                        String updatedUndecryptedData = undecryptedData + "; PATH: " + updatedPathStr;

                        System.out.println("UPDATED UNDECRYPTED DATA(" + getLocalName() + "): " + updatedUndecryptedData);
                        logger.info("UPDATED UNDECRYPTED DATA(" + getLocalName() + "): " + updatedUndecryptedData);

                        // Retrieve the symmetric key for the sender
                        SecretKey encryptionKey = symmetricKeys.get(senderName);
                        if (encryptionKey == null) {
                            System.out.println("No encryption key found for sender: " + senderName);
                            logger.severe("No encryption key found for sender: " + senderName);
                            return;
                        }

                        // Call communicateToWebsocket to send an acknowledgment
                        communicateToWebsocket(
                            senderName, // senderName only, without path
                            "VALUE", // messageType
                            updatedUndecryptedData, // undecrypted data with updated path
                            getLocalName(), // source
                            decryptedData.substring(timeIndex + "; TIME:".length()).trim(), // timestamp extracted from decrypted message
                            "Acknowledgement" // requestType
                        );

                        // Continue processing with decrypted data and updated path
                        propagateMessage(
                            messageContent + "; PATH: " + updatedPathStr + "; TIME: " + decryptedData.substring(timeIndex + "; TIME:".length()).trim(),
                            senderName
                        );

                    } else {
                        // Handle error if "; PATH:" is not found
                        System.out.println("Invalid decrypted message format. Missing '; PATH:'");
                        logger.severe("Invalid decrypted message format. Missing '; PATH:'");
                    }
     
                }else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("DataMSG:")) {
                    // Extract the encrypted message and HMAC from the content
                    
                	System.out.println("VALUE MESSAGE RECEIVED " + getLocalName() +  " FROM " + senderName);
                    // Find the index where the HMAC part starts
                    int hmacIndex = content.indexOf("; HMAC:");
                    
                    // Ensure the index is valid
                    if (hmacIndex == -1) {
                        System.out.println("Invalid message format. Missing '; HMAC:'");
                        logger.severe("Invalid message format. Missing '; HMAC:'");
                        return;
                    }

                    // Extract the encrypted message content
                    String encryptedMessage = content.substring("DataMSG:".length()).trim();

                    try {
                        // Decrypt the message
                        String decryptedMessage = decryptMessage(encryptedMessage, senderName);

                        // If decryption is successful, extract the message content without "; PATH:" and "; TIME:"
                        String processedMessage = decryptedMessage;
                        System.out.println("Processed Message 1( " + getLocalName() + " FROM " + senderName + " ): " + processedMessage);
                        logger.info("Processed Message 1( " + getLocalName() + " FROM " + senderName + " ): " + processedMessage);

                        // Remove "; PATH:" and "; TIME:" if present
                        int pathIndex = processedMessage.indexOf("; PATH: ");
                        if (pathIndex != -1) {
                            processedMessage = processedMessage.substring(0, pathIndex).trim();
                        }

                        int timeIndex = processedMessage.indexOf("; TIME:");
                        if (timeIndex != -1) {
                            processedMessage = processedMessage.substring(0, timeIndex).trim();
                        }
                        System.out.println("Processed Message 2(" + getLocalName() + "): " + processedMessage);
                        logger.info("PRM: " + processedMessage);

                        // Call visualizationApp.receiveAndUpdateNodes() with the processed message
                        visualizationApp.receiveAndUpdateNodes(processedMessage);
                        System.out.println("MasterAgent received and processed message from " + senderName + " : " + processedMessage);
                        logger.info("MasterAgent received and processed message: " + processedMessage);
                        

                    } catch (Exception e) {
                        // Handle any errors during decryption
                        System.err.println("Decryption failed: " + e.getMessage());
                        logger.severe("Decryption failed: " + e.getMessage());
                        e.printStackTrace();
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
                        String contentToWebsocket = content.substring(0, splicedContent.lastIndexOf("; TIME:")).trim();
                        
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
                                logger.info("ACK: BROADCAST " + getLocalName() + splicedContent);

                            } catch (Exception e) {
                                e.printStackTrace();
                            }

                            // Create a new ACLMessage with the spliced content
                            ACLMessage splicedMsg = msg.createReply();
                            splicedMsg.setPerformative(ACLMessage.PROPAGATE);
                            splicedMsg.setContent(splicedContent);
                            System.out.println("BROADCAST: " + splicedMsg);
                            logger.info("BROADCAST: " + splicedMsg);

                            // Forward the spliced message to neighbors
                            forwardMessageToNeighbors(splicedMsg);

                           
                        } else {
                            System.out.println("ERROR: Data corrupted. Received hash does not match recalculated hash.");
                            logger.severe("ERROR: Data corrupted. Received hash does not match recalculated hash.");
                        }
                    } else {
                        // Optionally log or handle duplicate message
                        // System.out.println(getAID().getLocalName() + " already received this message, not forwarding.");
                    }
                }else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("PUBLIC KEY: ")) {
                    try {
                    	System.out.println("PUBLIC 1(" + getLocalName() + "): " + senderName + " " + msg.getContent());
                    	logger.info("PUBLIC 1(" + getLocalName() + "): " + senderName + " " + msg.getContent());
                    	// Extract the public key, timestamp, and HMAC from the message
                        String publicKeyContent = content.substring("PUBLIC KEY: ".length(), content.indexOf("; TIME:")).trim();
                        System.out.println("PUBLIC 2(" + getLocalName() + "): " + publicKeyContent);
                        logger.info("PUBLIC 2(" + getLocalName() + "): " + publicKeyContent);
                        String timestamp = content.substring(content.indexOf("; TIME:") + "; TIME:".length(), content.indexOf("; HMAC:")).trim();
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
                        
                        String contentToWebsocket = content.substring(0, content.indexOf("; TIME:") + "; TIME:".length()).trim();

                        // Validate the hash
                        if (receivedHash.equals(recalculatedHash)) {
                            System.out.println(getLocalName() + ": Hash validated successfully.");
                            logger.info(getLocalName() + ": Hash validated successfully.");
                            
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
                            logger.info("WEB 3: " + getLocalName() + " " + senderName + " " + timestamp);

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
                            logger.info(getLocalName() + " sent encrypted keys to " + senderName + " A: " + responseMsg);
                            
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
                            logger.severe("ERROR: Data corruption. Hash value mismatch.");
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }else if (msg.getContent().startsWith("SYMMETRIC_AND_HMAC_KEYS: ")) {
                    try {
                        System.out.println("SYM 1(" + getLocalName() + "): " + msg.getContent());
                        logger.info("SYM 1(" + getLocalName() + "): " + msg.getContent());
                        
                        // Extract the portion before the "; HMAC:" which contains the encrypted symmetric and HMAC keys
                        String encryptedMessage = msg.getContent().substring("SYMMETRIC_AND_HMAC_KEYS: ".length(), msg.getContent().indexOf("; HMAC:")).trim();
                        System.out.println("SYM 2(" + getLocalName() + "): " + encryptedMessage);
                        logger.info("SYM 2(" + getLocalName() + "): " + encryptedMessage);

                        // Extract the received HMAC from the message
                        String receivedHMAC = msg.getContent().substring(msg.getContent().indexOf("; HMAC: ") + "; HMAC: ".length()).trim();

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
                                SecretKey finalSymmetricKey = new SecretKeySpec(Base64.getDecoder().decode(decryptedSymmetricKey), "AES");
                                hmacKeys.put(senderName, decryptedHMACKey);

                                // Store the decrypted symmetric key
                                symmetricKeys.put(senderName, finalSymmetricKey);

                                System.out.println(getLocalName() + ": Successfully received and stored keys from " + senderName);
                                logger.info(getLocalName() + ": Successfully received and stored keys from " + senderName);
                                System.out.println(getLocalName() + ": SymmetricKeys=" + symmetricKeys);
                                logger.info(getLocalName() + ": SymmetricKeys=" + symmetricKeys);
                                System.out.println(getLocalName() + ": HMACKeys=" + hmacKeys);
                                logger.info(getLocalName() + ": HMACKeys=" + hmacKeys);
                                System.out.println(getLocalName() + ": Received timestamp: " + timestamp);
                                logger.info(getLocalName() + ": Received timestamp: " + timestamp);

                                // Prepare the message for WebSocket communication without the "TIME: " and "HMAC:" fields
                                //String messageForWebSocket = encryptedMessage.replaceFirst("; TIME: [^;]*", "").trim();
                                
                                String contentToWebsocket = content.substring(0, content.indexOf("; HMAC:") + "; HMAC:".length()).trim();

                                // Call communicateToWebsocket() to acknowledge the receipt of the symmetric and HMAC keys
                                communicateToWebsocket(senderName, "ENCRYPTION", contentToWebsocket, getLocalName(), timestamp, "Acknowledgement");

                            } else {
                                System.out.println(getLocalName() + ": Error in decrypting the symmetric and HMAC keys.");
                                logger.severe(getLocalName() + ": Error in decrypting the symmetric and HMAC keys.");
                            }
                        } else {
                            System.out.println(getLocalName() + ": HMAC validation failed. Message integrity compromised.");
                            logger.severe(getLocalName() + ": HMAC validation failed. Message integrity compromised.");
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        System.out.println(getLocalName() + ": Error in processing received symmetric and HMAC keys.");
                        logger.severe(getLocalName() + ": Error in processing received symmetric and HMAC keys.");
                    }
                }else if (msg.getPerformative() == ACLMessage.PROPAGATE && content.startsWith("IPMSG:")) {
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
                            System.out.println("Invalid IP message format. Missing ';PATH:' or ';GOAL:'");
                            logger.severe("Invalid IP message format. Missing ';PATH:' or ';GOAL:'");
                        }
                    }
                }if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("RESOLVE:")) {
                    // Extract the content of the ACL message and remove the "RESOLVE:" prefix
                    content = msg.getContent().substring("RESOLVE:".length()).trim();

                    // Print the received message details
                    System.out.println("Received ACL Message:");
                    logger.info("Received ACL Message:");
                    System.out.println("Content: " + content);
                    logger.info("Content: " + content);
                    
                    String fault_resolve_message = String.format("The fault has been cleared successfully.\n\nFault Details:\nType: %s\nObject: %s\nTime: %s", 
                            fault_type, fault_object, fault_time);
                    
                    // Show an alert with fault details
                    Platform.runLater(() -> {
	                    visualizationApp.showAlert("Fault Cleared", fault_resolve_message);
                    
                    });

                    // Parse the content of the ACL message
                    String[] parts = content.split(";");
                    String faultType = null;
                    String faultObject = null;
                    String timestamp = null;

                    for (String part : parts) {
                        String[] keyValue = part.split(":");
                        if (keyValue.length == 2) {
                            switch (keyValue[0].trim()) {
                                case "FAULT_TYPE":
                                    faultType = keyValue[1].trim();
                                    break;
                                case "FAULT_OBJECT":
                                    faultObject = keyValue[1].trim();
                                    break;
                                case "TIME":
                                    timestamp = keyValue[1].trim();
                                    break;
                                default:
                                    System.out.println("Unknown key: " + keyValue[0].trim());
                                    logger.severe("Unknown key: " + keyValue[0].trim());
                            }
                        }
                    }

                    // Print the parsed details
                    System.out.printf("Visualization Rectification from %s: Fault Type: %s\nFault Object: %s\nTimestamp: %s\n",
                                      msg.getSender().getName(), faultType, faultObject, timestamp);
                    logger.info("Visualization Rectification from NodeAgent");

                    // Assuming visualizationApp is a reference to your visualization instance
                    if (visualizationApp != null) {
                    	Platform.runLater(() -> {
                    		
                    		// Reset fault variables
    	                    fault_added = "None";
    	                    fault_type = "None";
    	                    fault_object = "None";
    	                    fault_time = "None";
    	                    
                    		visualizationApp.rectify_line_fault();
                    	});
                    } else {
                        System.out.println("VisualizationApp instance is not available.");
                        logger.severe("VisualizationApp instance is not available.");
                    }
                }else if (msg.getPerformative() == ACLMessage.INFORM && msg.getContent().startsWith("ACK:")) {
                    // Handle acknowledgment messages
                    //System.out.println("Received acknowledgment from " + senderName);
                    //updateNodeStatus(senderName, true); // Update node status to green
                }
            } else {
                block();
            }
        }
    }
    
    protected void triggerControlPause() {
        // Switch the value of the control_pause variable
        control_pause = !control_pause;

        // Prepare JSON object for the WebSocket message
        JSONObject jsonMessage = new JSONObject();
        jsonMessage.put("requestType", "Control");
        jsonMessage.put("controlPause", control_pause);  // Use the updated control_pause variable
        jsonMessage.put("timestamp", getCurrentTimestamp());  // Get the current timestamp
        jsonMessage.put("source", getLocalName());  // Use getLocalName() for source

        // Convert JSON object to string
        String webSocketMessage = jsonMessage.toString();

        // Check if the WebSocket client is connected
        if (cassandraClient != null && cassandraClient.isOpen()) {
            // Send WebSocket message
            cassandraClient.send(webSocketMessage);
            System.out.println("Sent Control Pause message: " + webSocketMessage);
            logger.info("Sent Control Pause message: " + webSocketMessage);
        } else {
            System.out.println("WebSocket client not connected.");
            logger.info("WebSocket client not connected.");
        }
    }
    
    protected void triggerFault(String faultType, String faultObject, String timestamp) {
    	
        // Check if the WebSocket client is connected
        if (cassandraClient != null && cassandraClient.isOpen()) {
            // Handle the case where FaultObject is "S-ZMA"
            if ("S-ZMA".equals(faultObject)) {
                // Randomly select a bus_id from 1 to num_agents
                int randomBusId = (int) (Math.random() * num_agents) + 1;
                faultObject = "Bus" + randomBusId;
            }

            // Prepare JSON object for the WebSocket message
            JSONObject jsonMessage = new JSONObject();
            jsonMessage.put("requestType", "TriggerFault");
            jsonMessage.put("FaultType", faultType);  // From parameter
            jsonMessage.put("FaultObject", faultObject);  // Updated or from parameter
            jsonMessage.put("Source", getLocalName());  // Use getLocalName() for source
            jsonMessage.put("timestamp", timestamp);  // From parameter

            // Convert JSON object to string
            String webSocketMessage = jsonMessage.toString();

            // Send WebSocket message
            cassandraClient.send(webSocketMessage);
            System.out.println("Sent Fault message: " + webSocketMessage);
            logger.info("Sent Fault message: " + webSocketMessage);
        } else {
            System.out.println("WebSocket client not connected.");
            logger.severe("WebSocket client not connected.");
        }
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

        for (int neighbor : masterAgentNeighbors) {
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
                String updatedMessage = "IPMSG:" + messageContent + ";GOAL: " + updatedGoalList.toString() + ";PATH: "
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
                logger.severe("No node-specific data for current node ID " + nodeAgentId);
            }
        }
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
        logger.info(getLocalName() + " Extracted Path: " + pathStr);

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
                System.out.println(getAID().getLocalName() + " forwards updated message to , previously from " + senderName + " next: " + nextNodeLocalName + " : " + msg);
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
    
    // Define the communicateToWebsocket function
    private void communicateToWebsocket(String receiverBusId, String messageType, String message,
            String source, String timestamp, String requestType) {

	    // Determine if this is a Communication or Acknowledgement request
	    String seqKeySuffix = "Communication".equals(requestType) ? "_out" : "_ack";
	    String seqKey = receiverBusId + seqKeySuffix;
	
	    // Increment the appropriate sequence number
	    int sequenceNumber = seq_num.getOrDefault(seqKey, 0);
	    seq_num.put(seqKey, sequenceNumber + 1);
	    System.out.println("SEQ0(" + getLocalName() + "): " + seq_num);
	
	    // Prepare WebSocket request JSON object
	    JSONObject webSocketRequest = new JSONObject();
	    webSocketRequest.put("requestType", requestType);
	    webSocketRequest.put("receiver_bus_id", receiverBusId);
	    webSocketRequest.put("sequence_number", seq_num.get(seqKey));  // Use the updated sequence number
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
    
    private String generateEncryption(String message, SecretKey encryptionKey) throws Exception {
    	
        // Initialize the cipher for encryption using AES
    	System.out.println("GEN(" + getLocalName() + ")0: " + message);
    	logger.info("GEN(" + getLocalName() + ")0: " + message);
    	System.out.println("GEN(" + getLocalName() + ")1: " + encryptionKey);
    	logger.info("GEN(" + getLocalName() + ")1: " + encryptionKey);
        Cipher cipher = Cipher.getInstance("AES");
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey);

        // Encrypt the message
        byte[] encryptedBytes = cipher.doFinal(message.getBytes());
        
        System.out.println("GEN(" + getLocalName() + ")2: " + Base64.getEncoder().encodeToString(encryptedBytes));
        logger.info("GEN(" + getLocalName() + ")2: " + Base64.getEncoder().encodeToString(encryptedBytes));
        // Convert the encrypted bytes to a Base64 encoded string
        return Base64.getEncoder().encodeToString(encryptedBytes);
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
        logger.info("\nFinal Edges of the Directed Graph:");
        finalEdges.forEach(System.out::println);
        System.out.println();
        logger.info("\n");
        
        processDSS(dssFilePath);
        // Send neighbors to each NodeAgent
        createTransformerMulticastGroup(busConnections);
        
        createCapacitorMulticastGroup(busConnections);
        
        createLoadMulticastGroup(busConnections);
        
        createReactorMulticastGroup(busConnections);
        
        createGeneratorMulticastGroup(busConnections);
        
        sendNeighbors();
        
     // Initialize JavaFX toolkit
        new JFXPanel();

        // Run JavaFX application in a separate thread
        Platform.runLater(() -> {
            try {
                // Initialize the VisualizationApp
            	visualizationApp = new VisualizationApp();
                Stage stage = new Stage();
                visualizationApp.setMasterAgent(this);  // Set the NodeAgent reference in the VisualizationApp
                visualizationApp.setGraphData(nodeCoordinates, finalEdges, num_agents);
                visualizationApp.start(stage);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });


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
            // For outgoing edges from MasterAgent
            if (edge.from == MasterAgentID && edge.to != MasterAgentID) {
                if (!masterAgentNeighbors.contains(edge.to)) {
                    masterAgentNeighbors.add(edge.to);

                    // Populate seq_num with _out for outgoing neighbors
                    if (edge.to == MasterAgentID) {
                        // MasterAgent itself shouldn't add another "MasterAgent_out" entry here, skip
                    } else {
                        seq_num.put("NodeAgent" + edge.to + "_out", 0);
                    }
                }
            }
            
            // For incoming edges to MasterAgent
            if (edge.to == MasterAgentID) {
                if (edge.from != MasterAgentID) {

                    // Populate seq_num with _ack for incoming neighbors
                    seq_num.put("NodeAgent" + edge.from + "_ack", 0);
                }
            }
        }

        // Add _out and _ack sequence numbers for the MasterAgent itself
        seq_num.put(getLocalName() + "_out", 0);
        seq_num.put(getLocalName() + "_ack", 0);

        System.out.println("MasterAgentID Neighbors: " + masterAgentNeighbors);
        logger.info("MasterAgentID Neighbors: " + masterAgentNeighbors);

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
            logger.severe("Error reading the DSS file: " + e.getMessage());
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
                logger.info(bus + " is connected to buses: " + String.join(", ", details.connectedBuses));
                System.out.println(bus + " is connected via lines: " + String.join(", ", details.lines));
                logger.info(bus + " is connected via lines: " + String.join(", ", details.lines));
                System.out.println(bus + " is connected via transformers: " + String.join(", ", details.transformers));
                logger.info(bus + " is connected via transformers: " + String.join(", ", details.transformers));
                System.out.println(bus + " has reactors: " + String.join(", ", details.reactors));
                logger.info(bus + " has reactors: " + String.join(", ", details.reactors));
                System.out.println(bus + " has generators: " + String.join(", ", details.generators));
                logger.info(bus + " has generators: " + String.join(", ", details.generators));
                System.out.println(bus + " has capacitors: " + String.join(", ", details.capacitors));
                logger.info(bus + " has capacitors: " + String.join(", ", details.capacitors));
                System.out.println(bus + " has power sources: " + String.join(", ", details.powerSources));
                logger.info(bus + " has power sources: " + String.join(", ", details.powerSources));
                System.out.println(bus + " has loads: " + String.join(", ", details.loads));
                logger.info(bus + " has loads: " + String.join(", ", details.loads));
                System.out.println();
                logger.info("\n");
            }
        }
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
    
    private void createCapacitorMulticastGroup(Map<String, BusDetails> busConnections) {
    	
    	try {
            DFService.deregister(this);
            System.out.println(getAID().getName() + " deregistered successfully.");
            logger.info(getAID().getName() + " deregistered successfully.");
        } catch (FIPAException e) {
            e.printStackTrace();
        }
    	
        List<String> capacitorBuses = new ArrayList<>();

        // Iterate through busConnections to find buses connected to capacitors
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String bus = entry.getKey();
            BusDetails details = entry.getValue();

            // Check if the bus is connected to any capacitors
            if (!details.capacitors.isEmpty()) {
                capacitorBuses.add(bus);
            }
        }

        // Convert the bus names to AID objects
        List<AID> agentIDs = new ArrayList<>();
        for (String bus : capacitorBuses) {
            AID agentID = new AID("NodeAgent" + extractBusId(bus), AID.ISLOCALNAME);
            agentIDs.add(agentID);
        }

        // Create the multicast group
        if (!agentIDs.isEmpty()) {
            String capacitorGroupName = "CapacitorMulticast";
            createMulticastGroup(capacitorGroupName, agentIDs);
        }
    }
    
    private void createLoadMulticastGroup(Map<String, BusDetails> busConnections) {

        List<String> loadBuses = new ArrayList<>();

        // Iterate through busConnections to find buses connected to loads
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String bus = entry.getKey();
            BusDetails details = entry.getValue();

            // Check if the bus is connected to any loads
            if (!details.loads.isEmpty()) {
                loadBuses.add(bus);
            }
        }

        // Convert the bus names to AID objects
        List<AID> agentIDs = new ArrayList<>();
        for (String bus : loadBuses) {
            AID agentID = new AID("NodeAgent" + extractBusId(bus), AID.ISLOCALNAME);
            agentIDs.add(agentID);
        }

        // Create the multicast group
        if (!agentIDs.isEmpty()) {
            String loadGroupName = "LoadMulticast";
            createMulticastGroup(loadGroupName, agentIDs);
        }
    }
    
    private void createReactorMulticastGroup(Map<String, BusDetails> busConnections) {
        try {
            // Optionally deregister any existing service to avoid conflicts
            DFService.deregister(this);
            System.out.println(getAID().getName() + " deregistered successfully.");
            logger.info(getAID().getName() + " deregistered successfully.");
        } catch (FIPAException e) {
            e.printStackTrace();
        }

        List<String> reactorBuses = new ArrayList<>();
        Set<String> usedReactors = new HashSet<>();

        // Iterate through busConnections to find buses connected to reactors
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String bus = entry.getKey();
            BusDetails details = entry.getValue();

            // Check if the bus is connected to any reactors
            if (!details.reactors.isEmpty()) {
                for (String reactor : details.reactors) {
                    // Check if the reactor is already considered
                    if (!usedReactors.contains(reactor)) {
                        // Find the connected bus (lower ID logic)
                        String otherBus = findOtherBusConnectedToReactor(bus, reactor, busConnections);
                        if (otherBus != null) {
                            // Add the lower bus ID to the list
                            String lowerBus = extractBusId(bus) < extractBusId(otherBus) ? bus : otherBus;
                            if (!reactorBuses.contains(lowerBus)) {
                                reactorBuses.add(lowerBus);
                            }
                            usedReactors.add(reactor);
                        }
                    }
                }
            }
        }

        // Convert the bus names to AID objects
        List<AID> agentIDs = new ArrayList<>();
        for (String bus : reactorBuses) {
            AID agentID = new AID("NodeAgent" + extractBusId(bus), AID.ISLOCALNAME);
            agentIDs.add(agentID);
        }

        // Create the multicast group
        if (!agentIDs.isEmpty()) {
            String reactorGroupName = "ReactorMulticast";
            createMulticastGroup(reactorGroupName, agentIDs);
        }
    }

    // Helper method to find the other bus connected to a reactor
    private String findOtherBusConnectedToReactor(String bus, String reactor, Map<String, BusDetails> busConnections) {
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String otherBus = entry.getKey();
            BusDetails details = entry.getValue();

            // Check if the other bus is connected to the same reactor
            if (!otherBus.equals(bus) && details.reactors.contains(reactor)) {
                return otherBus;
            }
        }
        return null;
    }

    
    private void createTransformerMulticastGroup(Map<String, BusDetails> busConnections) {

        List<String> transformerBuses = new ArrayList<>();
        Set<String> usedTransformers = new HashSet<>();

        // Iterate through busConnections to find buses connected to transformers
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String bus = entry.getKey();
            BusDetails details = entry.getValue();

            // Check if the bus is connected to any transformers
            if (!details.transformers.isEmpty()) {
                for (String transformer : details.transformers) {
                    // Check if the transformer is already considered
                    if (!usedTransformers.contains(transformer)) {
                        // Find the connected bus (lower ID logic)
                        String otherBus = findOtherBusConnectedToTransformer(bus, transformer, busConnections);
                        if (otherBus != null) {
                            // Add the lower bus ID to the list
                            String lowerBus = extractBusId(bus) < extractBusId(otherBus) ? bus : otherBus;
                            if (!transformerBuses.contains(lowerBus)) {
                                transformerBuses.add(lowerBus);
                            }
                            usedTransformers.add(transformer);
                        }
                    }
                }
            }
        }

        // Convert the bus names to AID objects
        List<AID> agentIDs = new ArrayList<>();
        for (String bus : transformerBuses) {
            AID agentID = new AID("NodeAgent" + extractBusId(bus), AID.ISLOCALNAME);
            agentIDs.add(agentID);
        }

        // Create the multicast group
        if (!agentIDs.isEmpty()) {
            String transformerGroupName = "TransformerMulticast";
            createMulticastGroup(transformerGroupName, agentIDs);
        }
    }

    // Helper method to find the other bus connected to a transformer
    private String findOtherBusConnectedToTransformer(String bus, String transformer, Map<String, BusDetails> busConnections) {
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String otherBus = entry.getKey();
            BusDetails details = entry.getValue();

            // Check if the other bus is connected to the same transformer
            if (!otherBus.equals(bus) && details.transformers.contains(transformer)) {
                return otherBus;
            }
        }
        return null;
    }
    
    private void createGeneratorMulticastGroup(Map<String, BusDetails> busConnections) {

        List<String> generatorBuses = new ArrayList<>();

        // Iterate through busConnections to find buses connected to generators
        for (Map.Entry<String, BusDetails> entry : busConnections.entrySet()) {
            String bus = entry.getKey();
            BusDetails details = entry.getValue();

            // Check if the bus is connected to any generators
            if (!details.generators.isEmpty()) {
                generatorBuses.add(bus);
            }
        }

        // Convert the bus names to AID objects
        List<AID> agentIDs = new ArrayList<>();
        for (String bus : generatorBuses) {
            AID agentID = new AID("NodeAgent" + extractBusId(bus), AID.ISLOCALNAME);
            agentIDs.add(agentID);
        }

        // Create the multicast group
        if (!agentIDs.isEmpty()) {
            String generatorGroupName = "GeneratorMulticast";
            createMulticastGroup(generatorGroupName, agentIDs);
        }
    }

	  private int extractBusId(String busName) {
	      // Extract the numerical part of the bus name (e.g., "Bus4" -> 4)
	      return Integer.parseInt(busName.replace("Bus", ""));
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
	            logger.info("\nMulticast group '" + groupName + "' created with the following agents:");
	            for (AID member : initialMembers) {
	                System.out.println(" - " + member.getName());
	                logger.info(" - " + member.getName());
	            }
	            System.out.println();
	            logger.info("\n");
	            // Verify the creation of the multicast group
	            getMulticastGroupMembers(groupName);
	            
	            System.out.println();
	            logger.info("\n");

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
	              logger.info("Multicast group '" + groupName + "' not found.");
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
		                System.out.println("Service Name: " + serviceDesc.getName() + ", Service Type: " + serviceDesc.getType());
		                logger.info("Service Name: " + serviceDesc.getName() + ", Service Type: " + serviceDesc.getType());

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
	  
	  private Map<Integer, List<Integer>> buildAdjacencyList() {
	        Map<Integer, List<Integer>> adjacencyList = new HashMap<>();
	        for (Edge edge : finalEdges) {
	            adjacencyList.computeIfAbsent(edge.from, k -> new ArrayList<>()).add(edge.to);
	            adjacencyList.computeIfAbsent(edge.to, k -> new ArrayList<>()).add(edge.from); // Assuming bidirectional
	                                                                                           // edges
	        }
	        return adjacencyList;
	    }
	  
	// Function to construct multicast path
	    private void processMulticastMessage(String groupName) {
	        // Build adjacency list from edgeList
	        Map<Integer, List<Integer>> adjacencyList = buildAdjacencyList();

	        // Set the current NodeAgent as the source
	        int sourceNode = MasterAgentID; // Use nodeAgentId to get the source node ID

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
	                        logger.severe("Invalid Node ID in multicast group: " + aid.getLocalName());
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
	            logger.severe("No node-specific data for current node ID " + nodeAgentId);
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
	  
	    protected void triggerResolve(String unstableType, boolean balanceGrid, String unstablilityCause, String timestamp) {
	        if ("StabilizeGrid".equals(unstableType)) {
	            if (balanceGrid) {
	                // Determine the multicast group name based on unstableCause
	                String multicastGroupName = unstableCauseToGroupMap.get(unstablilityCause);

	                // WebSocket JSON request using cassandraClient
	                if (cassandraClient != null && cassandraClient.isOpen()) {
	                    // Prepare JSON object for the WebSocket message
	                    JSONObject jsonMessage = new JSONObject();
	                    jsonMessage.put("requestType", "ResolveFault");
	                    jsonMessage.put("FaultType", unstablilityCause);
	                    jsonMessage.put("timestamp", timestamp);
	                    jsonMessage.put("source", getLocalName());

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
	                
//	                // Proceed with multicast if the group is defined
//	                if (multicastGroupName != null) {
//	                    // Get the members of the multicast group
//	                    List<AID> members = getMulticastGroupMembers(multicastGroupName);
//
//	                    // Create the multicast path from MasterAgent to the multicast group members
//	                    processMulticastMessage(multicastGroupName);
//
//	                    // Send ACL message to each member
//	                    for (AID member : members) {
//	                        ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
//	                        msg.addReceiver(member);
//	                        msg.setContent(String.format("GRID FAULT: BALANCE_GRID:%b; UNSTABILITY_CAUSE:%s; TIME:%s",
//	                            balanceGrid, unstablilityCause, timestamp));
//	                        send(msg);
//	                        System.out.println("Sent ACL message to " + member.getName() + ": " + msg.getContent());
//	                        logger.info("Sent ACL message to " + member.getName() + ": " + msg.getContent());
//	                    }
//	                } else {
//	                    System.out.println("No multicast group found for unstable cause: " + unstablilityCause);
//	                    logger.severe("No multicast group found for unstable cause: " + unstablilityCause);
//	                }
	                
	                System.out.println("YIN-YANG");
	                String fault_resolve_message = String.format("The fault has been cleared successfully.\n\nFault Details:\nType: %s\nObject: %s\nTime: %s", 
		                    fault_type, fault_object, fault_time);
	                
	             // Show an alert with fault details
	                Platform.runLater(() -> {
	                    // Show an alert with fault details
	                    visualizationApp.showAlert("Fault Cleared", fault_resolve_message);
	                    
	                    // Reset fault-related variables
	                    fault_added = "None";
	                    fault_type = "None";
	                    fault_object = "None";
	                    fault_time = "None";

	                    // Call the function to rectify unstable fault
	                    System.out.println("Visualization Rectification Called!");
	                    visualizationApp.rectify_unstable_fault();
	                });
	               
	            }
	        } else if ("None".equals(unstableType)) {
	            if (cassandraClient != null && cassandraClient.isOpen()) {
	                // Prepare JSON object for the WebSocket message
	                JSONObject jsonMessage = new JSONObject();
	                jsonMessage.put("unstableType", "None");
	                jsonMessage.put("Source", getLocalName());
	                jsonMessage.put("timestamp", timestamp); // Add timestamp to the message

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
    
    protected static class Edge {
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
    
    protected void takeDown() {
        // System.out.println("Node Agent " + getAID().getName() + " is shutting
        // down.");
        if (cassandraClient != null && cassandraClient.isOpen()) {
        	cassandraClient.close();
        }
        
    }
}