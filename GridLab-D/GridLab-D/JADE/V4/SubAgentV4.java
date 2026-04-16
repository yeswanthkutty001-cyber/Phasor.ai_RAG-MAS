package demo;

import jade.core.AID;
import jade.core.Agent;
import jade.lang.acl.ACLMessage;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;

public class SubAgent extends Agent {

    private String nodeAgentName;
    private double x, y;
    private WebSocketJavaClient webSocketClient;

    protected void setup() {
        Object[] args = getArguments();
        if (args != null && args.length == 3) {
            nodeAgentName = (String) args[0];
            x = (double) args[1] + (Math.random() - 0.5) * 2; // Randomize position close to NodeAgent
            y = (double) args[2] + (Math.random() - 0.5) * 2; // Randomize position close to NodeAgent

            // Notify NodeAgent of its position
            ACLMessage msg = new ACLMessage(ACLMessage.INFORM);
            msg.addReceiver(new AID(nodeAgentName, AID.ISLOCALNAME));
            msg.setContent("SUB:" + getAID().getLocalName() + "," + x + "," + y);
            send(msg);

        }
    }

}
