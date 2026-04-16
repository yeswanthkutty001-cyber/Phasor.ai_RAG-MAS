package demo;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONArray;
import org.json.JSONObject;

import jade.core.AID;
import jade.lang.acl.ACLMessage;

import java.net.URI;
import java.net.URISyntaxException;

public class WebSocketJavaClient extends WebSocketClient {

    private int busId;
    private NodeAgent nodeAgent; // Reference to the NodeAgent

    public WebSocketJavaClient(URI serverUri, int busId, NodeAgent nodeAgent) {
        super(serverUri);
        this.busId = busId;
        this.nodeAgent = nodeAgent; // Initialize the reference
    }

    @Override
    public void onOpen(ServerHandshake handshakedata) {
        System.out.println("Connected to server");
        // Send busId to the server
        JSONObject request = new JSONObject();
        String arg = "bus" + busId;
        request.put("bus_id", arg);
        send(request.toString());
    }

    @Override
    public void onMessage(String message) {
        try {
            JSONArray jsonArray = new JSONArray(message);

            for (int i = 0; i < jsonArray.length(); i++) {
                JSONObject jsonObject = jsonArray.getJSONObject(i);

                String busId = jsonObject.getString("bus_id");
                String datetime = jsonObject.getString("datetime");
                String voltage = jsonObject.getString("voltage");
                String current = jsonObject.getString("current");
                String power = jsonObject.getString("power");
                String frequency = jsonObject.getString("frequency");

                System.out.println("DATA: Bus ID: " + busId + ", Datetime: " + datetime + ", Voltage: " + voltage
                        + ", Current: " + current + ", Power: " + power + ", Frequency: " + frequency);

                // Sending parsed data to MasterAgent
                ACLMessage dataMsg = new ACLMessage(ACLMessage.INFORM);
                AID masterAID = new AID("MasterAgent", AID.ISLOCALNAME);
                dataMsg.addReceiver(masterAID);
                dataMsg.setContent("DATA: Bus ID: " + busId + ", Datetime: " + datetime + ", Voltage: " + voltage
                        + ", Current: " + current + ", Power: " + power + ", Frequency: " + frequency);
                nodeAgent.send(dataMsg);
                // System.out.println("NODE AGENT: "+dataMsg);// Use nodeAgent to call send
                // method
            }
        } catch (Exception e) {
            e.printStackTrace();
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
}
