package demo;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonView;

import jade.core.AID;
import jade.lang.acl.ACLMessage;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public class WebSocketJavaClient extends WebSocketClient {

    private int busId;
    private NodeAgent nodeAgent; // Reference to the NodeAgent
    private MasterAgent masterAgent;

    // Constructor for NodeAgent
    public WebSocketJavaClient(URI serverUri, int busId, NodeAgent nodeAgent) {
        super(serverUri);
        this.busId = busId;
        this.nodeAgent = nodeAgent;
    }

    // Constructor for MasterAgent
    public WebSocketJavaClient(URI serverUri, int busId, MasterAgent masterAgent) {
        super(serverUri);
        this.busId = busId;
        this.masterAgent = masterAgent;
    }

    @Override
    public void onOpen(ServerHandshake handshakedata) {
        if (nodeAgent != null) {
            System.out.println(nodeAgent.getLocalName() + ": Connected to server");
        } else if (masterAgent != null) {
            System.out.println(masterAgent.getLocalName() + ": Master Connected to server");
        }
    }

    public void onMessage(String message) {
        // Print the raw incoming message
        // System.out.println("Incoming Data: " + message);

        // Initialize ObjectMapper for JSON parsing
        if (nodeAgent != null) {
            ObjectMapper objectMapper = new ObjectMapper();

            try {
                // Parse the JSON message
                JsonNode rootNode = objectMapper.readTree(message);

                // Extract bus_data and connected_objects_data
                JsonNode busDataArray = rootNode.path("bus_data");
                JsonNode connectedObjectsData = rootNode.path("connected_objects_data");

                // Organize data by timestamp
                Map<String, List<JsonNode>> busDataByTimestamp = organizeDataByTimestamp(busDataArray);
                Map<String, List<Map.Entry<String, JsonNode>>> objectsDataByTimestamp = organizeObjectsDataByTimestamp(
                        connectedObjectsData);

                // Print and build message timestamp-wise
                Set<String> allTimestamps = new TreeSet<>(busDataByTimestamp.keySet());
                allTimestamps.addAll(objectsDataByTimestamp.keySet());

                for (String timestamp : allTimestamps) {
                    StringBuilder messageBuilder = new StringBuilder();
                    messageBuilder.append("Timestamp: ").append(timestamp).append("\n");

                    // Append bus data for this timestamp
                    List<JsonNode> buses = busDataByTimestamp.getOrDefault(timestamp, Collections.emptyList());
                    if (!buses.isEmpty()) {
                        messageBuilder.append("  Bus Data:\n");
                        for (JsonNode busNode : buses) {
                            messageBuilder.append(formatBusAttributes(busNode)).append("\n");
                        }
                    }

                    // Append connected objects data for this timestamp
                    List<Map.Entry<String, JsonNode>> objects = objectsDataByTimestamp.getOrDefault(timestamp,
                            Collections.emptyList());
                    if (!objects.isEmpty()) {
                        messageBuilder.append("  Connected Objects Data:\n");
                        for (Map.Entry<String, JsonNode> entry : objects) {
                            String objectType = entry.getKey().split("\\.")[0].toLowerCase();
                            JsonNode objectsArray = entry.getValue();

                            // Convert objectType to lowercase and derive the correct field name
                            String objectTypeLower = objectType;
                            String objectIdField = objectTypeLower + "_id"; // e.g., "line_id", "load_id"

                            if (objectsArray.isArray()) {
                                for (JsonNode objectNode : objectsArray) {
                                    messageBuilder
                                            .append(formatObjectAttributes(objectNode, objectIdField, objectType));
                                }
                            } else {
                                messageBuilder.append(formatObjectAttributes(objectsArray, objectIdField, objectType));
                            }
                        }
                    }

                    // Replace the existing message sending code with this:
                    String messageContent = "DataMSG:" + messageBuilder.toString();
                    nodeAgent.initiateUNICAST("MasterAgent", messageContent);
                    System.out.println(nodeAgent.getLocalName() + " Started UNICAST to MasterAgent");
                    // Send the combined message to MasterAgent
                    // Send the combined message to MasterAgent
                    // ACLMessage dataMsg = new ACLMessage(ACLMessage.INFORM);
                    // AID masterAID = new AID("MasterAgent", AID.ISLOCALNAME);
                    // dataMsg.addReceiver(masterAID);
                    // dataMsg.setContent("DataMSG:" + messageBuilder.toString());
                    // nodeAgent.send(dataMsg);
                    // System.out.println("DataMSG: " + dataMsg);
                    // System.out.println(messageBuilder.toString());
                }
            } catch (Exception e) {
                System.out.println("Error parsing message: " + e.getMessage());
            }
        } else if (masterAgent != null) {
            try {
                System.out.println("MASTER MSG: " + message);

                // Initialize ObjectMapper for JSON parsing
                ObjectMapper objectMapper = new ObjectMapper();

                // Parse the JSON message
                JsonNode rootNode = objectMapper.readTree(message);

                // Extract circuit_data and misc_data arrays from the JSON
                JsonNode circuitDataArray = rootNode.path("circuit_data");
                JsonNode miscDataArray = rootNode.path("misc_data");

                // Organize data by timestamp
                Map<String, List<JsonNode>> circuitDataByTimestamp = organizeDataByTimestamp(circuitDataArray);
                Map<String, List<JsonNode>> miscDataByTimestamp = organizeDataByTimestamp(miscDataArray);

                // Create a set to hold all unique timestamps from both data sets
                Set<String> allTimestamps = new TreeSet<>(circuitDataByTimestamp.keySet());
                allTimestamps.addAll(miscDataByTimestamp.keySet());

                // Build the formatted data string
                StringBuilder organizedData = new StringBuilder();
                for (String timestamp : allTimestamps) {
                    organizedData.append("Timestamp: ").append(timestamp).append("\n");

                    // Append circuit data for this timestamp
                    List<JsonNode> circuitData = circuitDataByTimestamp.getOrDefault(timestamp,
                            Collections.emptyList());
                    if (!circuitData.isEmpty()) {
                        organizedData.append("  Circuit Data:\n");
                        for (JsonNode circuitNode : circuitData) {
                            organizedData.append(formatCircuitAttributes(circuitNode)).append("\n");
                        }
                    }

                    // Append misc data for this timestamp
                    List<JsonNode> miscData = miscDataByTimestamp.getOrDefault(timestamp, Collections.emptyList());
                    if (!miscData.isEmpty()) {
                        organizedData.append("  Misc Data:\n");
                        for (JsonNode miscNode : miscData) {
                            organizedData.append(formatMiscAttributes(miscNode)).append("\n");
                        }
                    }
                }

                // Update the data within the container of the MasterAgent
                Object containerVertex = masterAgent.containerObjects.get("MasterAgent_container");
                if (containerVertex != null) {
                    masterAgent.graph.getModel().setValue(containerVertex, organizedData.toString());
                }

            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    // Helper method to format circuit data attributes
    private String formatCircuitAttributes(JsonNode circuitNode) {
        StringBuilder sb = new StringBuilder();
        sb.append("    Circuit Name: ").append(circuitNode.path("circuit_name").asText()).append("\n");
        sb.append("    Frequency (Hz): ").append(circuitNode.path("freq_hz").asDouble()).append("\n");
        sb.append("    Reactive Power (kVAR): ").append(circuitNode.path("reac_pow_kvar").asDouble()).append("\n");
        sb.append("    Real Power (kW): ").append(circuitNode.path("real_pow_kw").asDouble()).append("\n");
        return sb.toString();
    }

    // Helper method to format misc data attributes
    private String formatMiscAttributes(JsonNode miscNode) {
        StringBuilder sb = new StringBuilder();
        sb.append("    Misc ID: ").append(miscNode.path("misc_id").asText()).append("\n");
        sb.append("    kV Rated: ").append(miscNode.path("kv_rated").asDouble()).append("\n");
        sb.append("    kVAR Output: ").append(miscNode.path("kvar_output").asDouble()).append("\n");
        sb.append("    kVAR Rated: ").append(miscNode.path("kvar_rated").asDouble()).append("\n");
        sb.append("    kW Output: ").append(miscNode.path("kw_output").asDouble()).append("\n");
        sb.append("    kW Rated: ").append(miscNode.path("kw_rated").asDouble()).append("\n");
        return sb.toString();
    }

    // Helper methods to format attributes for each type of object
    private String formatBusAttributes(JsonNode busNode) {
        return String.format("    ID: %s\n    Timestamp: %s\n    VA Angle (deg): %s\n    VA Magnitude (kV): %s\n" +
                "    VB Angle (deg): %s\n    VB Magnitude (kV): %s\n    VC Angle (deg): %s\n    VC Magnitude (kV): %s",
                busNode.path("bus_id").asText(),
                busNode.path("timestamp").asText(),
                busNode.path("va_ang_deg").asText(),
                busNode.path("va_mag_kv").asText(),
                busNode.path("vb_ang_deg").asText(),
                busNode.path("vb_mag_kv").asText(),
                busNode.path("vc_ang_deg").asText(),
                busNode.path("vc_mag_kv").asText());
    }

    private String formatObjectAttributes(JsonNode objectNode, String objectIdField, String objectType) {
        StringBuilder attributes = new StringBuilder();
        attributes.append("\n    Object Type: ").append(objectType).append("\n");
        // attributes.append(" Object Node: ").append(objectNode).append("\n");
        attributes.append("        ID: ").append(objectNode.path(objectIdField).asText()).append("\n");
        attributes.append("        Timestamp: ").append(objectNode.path("timestamp").asText()).append("\n");

        // Print attributes based on object type
        if (objectType.contains("line")) {
            attributes.append(formatLineAttributes(objectNode));
        } else if (objectType.contains("load")) {
            attributes.append(formatLoadAttributes(objectNode));
        } else if (objectType.contains("transformer")) {
            attributes.append(formatTransformerAttributes(objectNode));
        } else if (objectType.contains("capacitor")) {
            attributes.append(formatCapacitorAttributes(objectNode));
        } else if (objectType.contains("generator")) {
            attributes.append(formatGeneratorAttributes(objectNode));
        } else if (objectType.contains("reactor")) {
            attributes.append(formatReactorAttributes(objectNode));
        }

        return attributes.toString();
    }

    private String formatLineAttributes(JsonNode objectNode) {
        return String.format("        IA Angle (deg): %s\n        IA Magnitude (A): %s\n" +
                "        IB Angle (deg): %s\n        IB Magnitude (A): %s\n" +
                "        IC Angle (deg): %s\n        IC Magnitude (A): %s\n" +
                "        Negative Sequence (kV): %s\n        Positive Sequence (kV): %s\n" +
                "        Zero Sequence (kV): %s",
                objectNode.path("ia_ang_deg").asText(),
                objectNode.path("ia_mag_a").asText(),
                objectNode.path("ib_ang_deg").asText(),
                objectNode.path("ib_mag_a").asText(),
                objectNode.path("ic_ang_deg").asText(),
                objectNode.path("ic_mag_a").asText(),
                objectNode.path("neg_seq_kv").asText(),
                objectNode.path("pos_seq_kv").asText(),
                objectNode.path("zero_seq_kv").asText());
    }

    private String formatLoadAttributes(JsonNode objectNode) {
        return String.format("        KV Rated: %s\n        KVAR Output: %s\n" +
                "        KVAR Rated: %s\n        KW Output: %s\n" +
                "        KW Rated: %s",
                objectNode.path("kv_rated").asText(),
                objectNode.path("kvar_output").asText(),
                objectNode.path("kvar_rated").asText(),
                objectNode.path("kw_output").asText(),
                objectNode.path("kw_rated").asText());
    }

    private String formatTransformerAttributes(JsonNode objectNode) {
        return String.format("        KVAR Output: %s\n        KW Output: %s\n" +
                "        WDG1 KVA: %s\n        WDG2 KVA: %s",
                objectNode.path("kvar_output").asText(),
                objectNode.path("kw_output").asText(),
                objectNode.path("wdg1_kva").asText(),
                objectNode.path("wdg2_kva").asText());
    }

    private String formatCapacitorAttributes(JsonNode objectNode) {
        return String.format("        KVAR Output: %s\n        KVAR Rated: %s\n" +
                "        KW Output: %s",
                objectNode.path("kvar_output").asText(),
                objectNode.path("kvar_rated").asText(),
                objectNode.path("kw_output").asText());
    }

    private String formatGeneratorAttributes(JsonNode objectNode) {
        return String.format("        KVA Rated: %s\n        KVAR Output: %s\n" +
                "        KW Output: %s\n        Power Factor: %s",
                objectNode.path("kva_rated").asText(),
                objectNode.path("kvar_output").asText(),
                objectNode.path("kw_output").asText(),
                objectNode.path("power_factor").asText());
    }

    private String formatReactorAttributes(JsonNode objectNode) {
        return String.format("        KVAR Output: %s\n        KVAR Rated: %s\n" +
                "        KW Output: %s",
                objectNode.path("kvar_output").asText(),
                objectNode.path("kvar_rated").asText(),
                objectNode.path("kw_output").asText());
    }

    private Map<String, List<JsonNode>> organizeDataByTimestamp(JsonNode data) {
        Map<String, List<JsonNode>> dataByTimestamp = new TreeMap<>();
        if (data.isArray()) {
            for (JsonNode node : data) {
                String timestamp = node.path("timestamp").asText();
                dataByTimestamp.computeIfAbsent(timestamp, k -> new ArrayList<>()).add(node);
            }
        }
        return dataByTimestamp;
    }

    private Map<String, List<Map.Entry<String, JsonNode>>> organizeObjectsDataByTimestamp(JsonNode data) {
        Map<String, List<Map.Entry<String, JsonNode>>> objectsByTimestamp = new TreeMap<>();
        if (data.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = data.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                String key = field.getKey();
                JsonNode value = field.getValue();
                if (value.isArray()) {
                    for (JsonNode objectNode : value) {
                        String timestamp = objectNode.path("timestamp").asText();
                        objectsByTimestamp.computeIfAbsent(timestamp, k -> new ArrayList<>())
                                .add(new AbstractMap.SimpleEntry<>(key, objectNode));
                    }
                } else {
                    String timestamp = value.path("timestamp").asText();
                    objectsByTimestamp.computeIfAbsent(timestamp, k -> new ArrayList<>())
                            .add(new AbstractMap.SimpleEntry<>(key, value));
                }
            }
        }
        return objectsByTimestamp;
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
