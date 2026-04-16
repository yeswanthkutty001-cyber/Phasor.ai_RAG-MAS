import org.java_websocket.client.WebSocketClient;

import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONArray;
import org.json.JSONObject;

import jade.core.AID;
import jade.lang.acl.ACLMessage;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

public class WebSocketJavaClient extends WebSocketClient {

    private NodeAgent nodeAgent; // Reference to the NodeAgent
    private String role;

    public WebSocketJavaClient(URI serverUri, NodeAgent nodeAgent, String role) {
        super(serverUri);
        this.nodeAgent = nodeAgent; // Initialize the reference
        this.role = role; // Set the role
    }

    @Override
    public void onOpen(ServerHandshake handshakedata) {
        System.out.println(role+": Connected to server");
    }

    @Override
    public void onMessage(String message) {
        //System.out.println("WEBSOCKET: " + message);
        try {
            JSONObject jsonObject = new JSONObject(message);
            String requestType = jsonObject.getString("request_type");

            if ("sender".equals(role)) {
                handleSenderOperations(jsonObject, requestType);
            } else if ("receiver".equals(role)) {
                handleReceiverOperations(jsonObject, requestType);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void handleSenderOperations(JSONObject jsonObject, String requestType) throws Exception {
        if ("data".equals(requestType)) {
            JSONArray dataArray = jsonObject.getJSONArray("data");

            for (int i = 0; i < dataArray.length(); i++) {
                JSONObject dataObject = dataArray.getJSONObject(i);

                String busId = dataObject.getString("bus_id");
                String datetime = dataObject.getString("datetime");
                String voltage = dataObject.getString("voltage");
                String current = dataObject.getString("current");
                String power = dataObject.getString("power");
                String frequency = dataObject.getString("frequency");

                // Retrieve data quality flag
                boolean dataQuality = nodeAgent.getDataQuality();

                // Prepare the data to encrypt
                String dataToEncrypt = "DATA: Bus ID: " + busId +
                        ", Datetime: " + datetime +
                        ", Voltage: " + voltage +
                        ", Current: " + current +
                        ", Power: " + power +
                        ", Frequency: " + frequency +
                        ", Data Quality: " + dataQuality;

                // Encrypt the data
                String encryptedData = nodeAgent.encryptMessage(dataToEncrypt);

                // Generate HMAC for the encrypted data
                String hmac = nodeAgent.generateHMAC(encryptedData, nodeAgent.getHMACKey());

                // Combine encrypted data and HMAC
                String messageToSend = encryptedData + ":" + hmac;

                // Sending encrypted data and HMAC to NodeAgent
                ACLMessage dataMsg = new ACLMessage(ACLMessage.INFORM);
                AID receiverAID = new AID("receiverAgent", AID.ISLOCALNAME); // Replace with actual receiver Agent name
                dataMsg.addReceiver(receiverAID);
                dataMsg.setContent("ENCRYPTED_MESSAGE: " + messageToSend);
                nodeAgent.send(dataMsg);
                System.out.println(dataMsg.getContent());
                }
        } else if ("retransmitted_data".equals(requestType)) {
            JSONArray dataArray = jsonObject.getJSONArray("data");

            for (int i = 0; i < dataArray.length(); i++) {
                JSONObject dataObject = dataArray.getJSONObject(i);

                String busId = dataObject.getString("bus_id");
                String datetime = dataObject.getString("datetime");
                String voltage = dataObject.getString("voltage");
                String current = dataObject.getString("current");
                String power = dataObject.getString("power");
                String frequency = dataObject.getString("frequency");

                // Encrypt data with symmetric key using NodeAgent's method
                String dataToEncrypt = "RETRANSMITTED_DATA: Bus ID: " + busId + ", Datetime: " + datetime +
                        ", Voltage: " + voltage + ", Current: " + current +
                        ", Power: " + power + ", Frequency: " + frequency;
                String encryptedData = nodeAgent.encryptMessage(dataToEncrypt);

                // Calculate HMAC for the encrypted data
                String hmacValue = nodeAgent.generateHMAC(encryptedData, nodeAgent.getHMACKey());

                // Sending encrypted data along with HMAC
                ACLMessage dataMsg = new ACLMessage(ACLMessage.INFORM);
                AID receiverAID = new AID("receiverAgent", AID.ISLOCALNAME); // Replace with actual receiver Agent name
                dataMsg.addReceiver(receiverAID);
                dataMsg.setContent("RETRANSMITTED_DATA: " + hmacValue + ":" + encryptedData);
                nodeAgent.send(dataMsg);
            }
        }
    }

    private void handleReceiverOperations(JSONObject jsonObject, String requestType) throws Exception {
        if ("retransmission_request_receiver".equals(requestType)) {
            String busId = jsonObject.getString("bus_id");
            String missingTime = jsonObject.getString("missing_time");

            handleRetransmission(busId, missingTime);
        }
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        System.out.println("Connection closed: " + reason);
    }

    @Override
    public void onError(Exception ex) {
        ex.printStackTrace();
    }

    // Setter for NodeAgent reference
    public void setNodeAgent(NodeAgent nodeAgent) {
        this.nodeAgent = nodeAgent;
    }

    // Method to handle retransmission request
    public void handleRetransmission(String busId, String missingTime) {
        try {
        	// Create the request string
            String requestToEncrypt = "Bus ID: " + busId + ", Missing Time: " + missingTime;
            
            // Encrypt the request
            String encryptedRequest = nodeAgent.encryptMessage(requestToEncrypt);
            
            // Generate HMAC for the encrypted request
            String hmacValue = nodeAgent.generateHMAC(encryptedRequest, nodeAgent.getHMACKey());
            
            // Prepare the final message with HMAC and encrypted request
            String messageContent = hmacValue + ":" + encryptedRequest;

            // Sending the retransmission request to NodeAgent
            ACLMessage retransmissionMsg = new ACLMessage(ACLMessage.INFORM);
            AID receiverAID = new AID("senderAgent", AID.ISLOCALNAME); // Replace with actual sender Agent name
            retransmissionMsg.addReceiver(receiverAID);
            retransmissionMsg.setContent("RETRANSMISSION_REQUEST: " + messageContent);
            nodeAgent.send(retransmissionMsg);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
