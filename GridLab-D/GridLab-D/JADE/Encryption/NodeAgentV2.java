import jade.core.Agent;

import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.OneShotBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

public class NodeAgent extends Agent {
    private PublicKey publicKey;
    private PrivateKey privateKey;
    private SecretKey symmetricKey;
    private WebSocketJavaClient webSocketClient;
    private String role; // "sender" or "receiver"
    private String hmacKey;
    private boolean dataQuality = false; 

    @Override
    protected void setup() {
        // Get the role (sender or receiver)
        Object[] args = getArguments();
        if (args != null && args.length > 0) {
            role = (String) args[0];
        }
        
        System.out.println(getLocalName() + " agent created as " + role);
        
        URI serverUri;
        try {
            serverUri = new URI("ws://192.168.1.11:8765"); // Replace with actual server IP
            webSocketClient = new WebSocketJavaClient(serverUri, NodeAgent.this, role);
            webSocketClient.connect();
        } catch (URISyntaxException e) {
            e.printStackTrace();
        }

        // Generate asymmetric key pair if receiver
        if ("receiver".equals(role)) {
            generateAsymmetricKeyPair();
            addBehaviour(new SendPublicKeyBehaviour());
            addBehaviour(new ReceiveBehaviour()); // Add ReceiveMessageBehaviour for receiving messages
        } else if ("sender".equals(role)) {
        	addBehaviour(new SendMessageBehaviour(this, 5000));
            addBehaviour(new ReceiveBehaviour());
        }
    }



    private void generateAsymmetricKeyPair() {
        try {
            KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
            keyGen.initialize(2048);
            KeyPair keyPair = keyGen.generateKeyPair();
            publicKey = keyPair.getPublic();
            privateKey = keyPair.getPrivate();
            System.out.println("RECEIVER: Aysmmetric Key Generated");
        } catch (Exception e) {
            e.printStackTrace();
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

    private String encryptSymmetricKey(PublicKey publicKey, SecretKey symmetricKey) {
        try {
            Cipher cipher = Cipher.getInstance("RSA");
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            byte[] encryptedKey = cipher.doFinal(symmetricKey.getEncoded());
            return Base64.getEncoder().encodeToString(encryptedKey);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    private SecretKey decryptSymmetricKey(PrivateKey privateKey, String encryptedKey) {
        try {
            Cipher cipher = Cipher.getInstance("RSA");
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] decodedKey = Base64.getDecoder().decode(encryptedKey);
            byte[] decryptedKey = cipher.doFinal(decodedKey);
            return new SecretKeySpec(decryptedKey, 0, decryptedKey.length, "AES");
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
    
    protected String generateHMAC(String data, String key) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKeySpec = new SecretKeySpec(key.getBytes(), "HmacSHA256");
        mac.init(secretKeySpec);
        byte[] hmacBytes = mac.doFinal(data.getBytes());
        return Base64.getEncoder().encodeToString(hmacBytes);
    }



 // Behavior for the receiver to send its public key
    private class SendPublicKeyBehaviour extends OneShotBehaviour {
        @Override
        public void action() {
            ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
            msg.addReceiver(getAID("senderAgent"));
            msg.setContent("PUBLIC KEY: " + Base64.getEncoder().encodeToString(publicKey.getEncoded()));
            send(msg);
            System.out.println("RECEIVER: Public Key Sent");
        }
    }


    // Behavior for the sender to receive the public key and send the encrypted symmetric key
//    private class ReceivePublicKeyBehaviour extends CyclicBehaviour {
//        @Override
//        public void action() {
//            MessageTemplate mt = MessageTemplate.MatchPerformative(ACLMessage.INFORM);
//            ACLMessage msg = receive(mt);
//            if (msg != null) {
//                try {
//                    byte[] publicKeyBytes = Base64.getDecoder().decode(msg.getContent());
//                    KeyFactory keyFactory = KeyFactory.getInstance("RSA");
//                    X509EncodedKeySpec keySpec = new X509EncodedKeySpec(publicKeyBytes);
//                    PublicKey receiverPublicKey = keyFactory.generatePublic(keySpec);
//
//                    // Generate the symmetric key
//                    symmetricKey = generateSymmetricKey();
//                    String encryptedSymmetricKey = encryptSymmetricKey(receiverPublicKey, symmetricKey);
//
//                    ACLMessage reply = new ACLMessage(ACLMessage.INFORM);
//                    reply.addReceiver(msg.getSender());
//                    reply.setContent(encryptedSymmetricKey);
//                    send(reply);
//                    
//                    System.out.println("SENDER: Received Public Key and Sent Symmetric Key");
//
//                    // Transition to secure communication
//                    addBehaviour(new SendMessageBehaviour());
////                    addBehaviour(new ReceiveMessageBehaviour());
//
//                } catch (Exception e) {
//                    e.printStackTrace();
//                }
//            } else {
//                block();
//            }
//        }
//    }

    private class ReceiveBehaviour extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchPerformative(ACLMessage.INFORM);
            ACLMessage msg = receive(mt);
            if (msg != null) {
                try {
                    if ("sender".equals(role)) {
                        // Sender receives public key from receiver
                        if (msg.getContent().startsWith("PUBLIC KEY: ")) {
                            String publicKeyContent = msg.getContent().substring("PUBLIC KEY: ".length());
                            byte[] publicKeyBytes = Base64.getDecoder().decode(publicKeyContent);
                            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
                            X509EncodedKeySpec keySpec = new X509EncodedKeySpec(publicKeyBytes);
                            PublicKey receiverPublicKey = keyFactory.generatePublic(keySpec);
                            System.out.println(getLocalName() + " received public key from " + msg.getSender().getLocalName());

                            // Sender generates and sends encrypted symmetric key to receiver
                            symmetricKey = generateSymmetricKey();
                            String encryptedSymmetricKey = encryptSymmetricKey(receiverPublicKey, symmetricKey);

                            // Generate HMAC key
                            String hmacKey = generateHMACKey();
                            NodeAgent.this.setHMACKey(hmacKey);
                            String encryptedHMACKey = encryptSymmetricKey(receiverPublicKey, new SecretKeySpec(hmacKey.getBytes(), "AES"));

                            sendEncryptedSymmetricKey(encryptedSymmetricKey, encryptedHMACKey);
                        } else if (msg.getContent().startsWith("RETRANSMISSION_REQUEST: ")) {
                            String encryptedRequest = msg.getContent().substring("RETRANSMISSION_REQUEST: ".length());
                            try {
                            	// Split the HMAC and the encrypted request
                                String[] parts = encryptedRequest.split(":");
                                String receivedHmac = parts[0]; // Extract the HMAC
                                String encryptedData = parts[1]; // Extract the encrypted request

                                // Decrypt the encrypted request
                                String decryptedRequest = decryptMessage(encryptedData); // Assuming you have this method

                                // Parse the decrypted request string to extract busId and missingTime
                                String[] requestParts = decryptedRequest.split(", ");
                                String busId = requestParts[0].substring("Bus ID: ".length());
                                String missingTime = requestParts[1].substring("Missing Time: ".length());

                                // Verify the HMAC
                                String calculatedHmac = generateHMAC(encryptedData, NodeAgent.this.getHMACKey()); // Generate HMAC based on the encrypted data
                                if (calculatedHmac.equals(receivedHmac)) {
                                    // HMAC is valid, perform retransmission logic
                                    handleRetransmission(busId, missingTime);
                                } else {
                                    System.out.println("HMAC verification failed. Ignoring retransmission request.");
                                }
                            } catch (Exception e) {
                                e.printStackTrace();
                            }
                        }
                    } else if ("receiver".equals(role)) {
                        // Receiver receives encrypted symmetric key and HMAC key from sender
                        if (msg.getContent().startsWith("SYMMETRIC KEY: ")) {
                            String[] keys = msg.getContent().substring("SYMMETRIC KEY: ".length()).split("; HMAC KEY: ");
                            String encryptedSymmetricKey = keys[0].trim();
                            String encryptedHMACKey = keys[1].trim();

                            symmetricKey = decryptSymmetricKey(privateKey, encryptedSymmetricKey);
                            String hmacKey = new String(decryptSymmetricKey(privateKey, encryptedHMACKey).getEncoded());
                            NodeAgent.this.setHMACKey(hmacKey);

                            System.out.println(getLocalName() + " received and decrypted symmetric key and HMAC key from " + msg.getSender().getLocalName());
                        } else if (msg.getContent().startsWith("ENCRYPTED_MESSAGE: ")) {
                        	 String receivedMessage = msg.getContent().substring("ENCRYPTED_MESSAGE: ".length());
                        	    String[] parts = receivedMessage.split(":");
                        	    String encryptedData = parts[0];
                        	    String receivedHMAC = parts[1];

                        	    // Verify HMAC
                        	    String calculatedHMAC = generateHMAC(encryptedData, NodeAgent.this.getHMACKey());
                        	    if (!calculatedHMAC.equals(receivedHMAC)) {
                        	        System.out.println("HMAC verification failed. Data integrity compromised.");
                        	        return;
                        	    }
                        	    System.out.println("RECEIVER: HMAC Verification Passed.\n");
                        	    // Decrypt data if HMAC is verified
                        	    String decryptedData = decryptMessage(encryptedData);
                        	    System.out.println("RECEIVER: " + decryptedData);

                        	    // Parse the decrypted data to check the data quality flag
                        	    String[] dataParts = decryptedData.split(", ");
                        	    boolean dataQuality = false;

                        	    for (String part : dataParts) {
                        	        if (part.startsWith("Data Quality: ")) {
                        	            dataQuality = Boolean.parseBoolean(part.substring("Data Quality: ".length()));
                        	            break;
                        	        }
                        	    }

                        	    // Check data quality
                        	    if (!dataQuality) {
                        	        System.out.println("WARNING: Data quality is false. Possible data integrity issues.");
                        	    }

                        	    // Send decrypted data to Python WebSocket server for duplicacy check
                        	    JSONObject request = new JSONObject();
                        	    request.put("request_type", "data_store");  // Add a request type field
                        	    request.put("data", decryptedData);

                        	    webSocketClient.send(request.toString());
                        } else if (msg.getContent().startsWith("RETRANSMITTED_DATA: ")) {
                        	// Handle the encrypted retransmitted data from sender
                            String[] parts = msg.getContent().substring("RETRANSMITTED_DATA: ".length()).split(":");
                            String hmacValue = parts[0]; // Extract HMAC value
                            String encryptedRetransmittedData = parts[1]; // Extract encrypted data

                            // Decrypt the received data
                            String retransmittedData = decryptMessage(encryptedRetransmittedData);
                            System.out.println("RECEIVER: " + retransmittedData);

                            // Verify the HMAC
                            String computedHMAC = generateHMAC(encryptedRetransmittedData, NodeAgent.this.getHMACKey());
                            if (hmacValue.equals(computedHMAC)) {
                                // HMAC is valid, proceed to send data to Python WebSocket server
                                JSONObject retransmissionRequest = new JSONObject();
                                retransmissionRequest.put("request_type", "retransmission_data_receiver");
                                retransmissionRequest.put("data", retransmittedData);  // Ensure this is in the expected format

                                webSocketClient.send(retransmissionRequest.toString());
                            } else {
                                System.out.println("HMAC verification failed. Data may be tampered.");
                            }
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            } else {
                block();
            }
        }
    }


    
    private void handleRetransmission(String busId, String missingTime) {
        try {
            // Create a JSON object for the retransmission request
            JSONObject request = new JSONObject();
            request.put("request_type", "retransmission_request_sender");
            request.put("bus_id", busId);
            request.put("missing_time", missingTime);

            // Send the retransmission request to the WebSocket server
            webSocketClient.send(request.toString());
            System.out.println("SENDER: RETRANSMISSION REQUEST: sent for bus ID " + busId + " at " + missingTime + request);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }


    private void sendEncryptedSymmetricKey(String encryptedSymmetricKey, String encryptedHMACKey) {
        ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
        msg.addReceiver(getAID("receiverAgent"));
        msg.setContent("SYMMETRIC KEY: " + encryptedSymmetricKey + "; HMAC KEY: " + encryptedHMACKey);
        send(msg);
        System.out.println("SENDER: Encrypted Symmetric Key and HMAC Key Sent " + msg.getContent());
    }





        private class SendMessageBehaviour extends TickerBehaviour {

            public SendMessageBehaviour(Agent a, long period) {
                super(a, period);
            }

            protected void onTick() {
                if (symmetricKey != null) {
                    try {
                        System.out.println("\nSENDER: Sending Message");
                        // Send a request to receive data from Cassandra
                        JSONObject request = new JSONObject();
                        request.put("request_type", "data"); // Example request type
                        request.put("bus_id", "bus1"); // Example bus_id
                        webSocketClient.send(request.toString());
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }
        }




    protected String encryptMessage(String message) {
        try {
            Cipher cipher = Cipher.getInstance("AES");
            cipher.init(Cipher.ENCRYPT_MODE, symmetricKey);
            byte[] encryptedBytes = cipher.doFinal(message.getBytes());
            return Base64.getEncoder().encodeToString(encryptedBytes);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    private String decryptMessage(String encryptedMessage) {
        try {
            Cipher cipher = Cipher.getInstance("AES");
            cipher.init(Cipher.DECRYPT_MODE, symmetricKey);
            byte[] decodedBytes = Base64.getDecoder().decode(encryptedMessage);
            byte[] decryptedBytes = cipher.doFinal(decodedBytes);
            return new String(decryptedBytes);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
    
    protected void setHMACKey(String hmacKey) {
        this.hmacKey = hmacKey;
    }

    protected String getHMACKey() {
        return hmacKey;
    }
    
    protected void setDataQuality(boolean dataQuality) {
        this.dataQuality = dataQuality;
    }

    protected boolean getDataQuality() {
        return dataQuality;
    }

 
}

