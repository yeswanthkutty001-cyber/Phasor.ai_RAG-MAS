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
                String timestamp = jsonObject.getString("timestamp"); // Adjust to match your timestamp format
                double VaMagKv = jsonObject.getDouble("va_mag_kv");
                double VaAngDeg = jsonObject.getDouble("va_ang_deg");
                double VbMagKv = jsonObject.getDouble("vb_mag_kv");
                double VbAngDeg = jsonObject.getDouble("vb_ang_deg");
                double VcMagKv = jsonObject.getDouble("vc_mag_kv");
                double VcAngDeg = jsonObject.getDouble("vc_ang_deg");

                System.out.println("DATA: Bus ID: " + busId + ", Timestamp: " + timestamp +
                                   ", Va Magnitude (kV): " + VaMagKv + ", Va Angle (degrees): " + VaAngDeg +
                                   ", Vb Magnitude (kV): " + VbMagKv + ", Vb Angle (degrees): " + VbAngDeg +
                                   ", Vc Magnitude (kV): " + VcMagKv + ", Vc Angle (degrees): " + VcAngDeg);

                // Sending parsed data to MasterAgent
                ACLMessage dataMsg = new ACLMessage(ACLMessage.INFORM);
                AID masterAID = new AID("MasterAgent", AID.ISLOCALNAME);
                dataMsg.addReceiver(masterAID);
                dataMsg.setContent("DATA: Bus ID: " + busId + ", Timestamp: " + timestamp +
                                   ", VA Magnitude (kV): " + VaMagKv + ", VA Angle (degrees): " + VaAngDeg +
                                   ", VB Magnitude (kV): " + VbMagKv + ", VB Angle (degrees): " + VbAngDeg +
                                   ", VC Magnitude (kV): " + VcMagKv + ", VC Angle (degrees): " + VcAngDeg);
                nodeAgent.send(dataMsg);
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
