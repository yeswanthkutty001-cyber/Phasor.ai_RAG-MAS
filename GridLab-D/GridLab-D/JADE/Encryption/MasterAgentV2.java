import jade.core.Agent;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.core.behaviours.OneShotBehaviour;
import jade.wrapper.AgentContainer;
import jade.wrapper.AgentController;
import jade.wrapper.StaleProxyException;

public class MasterAgent extends Agent {

    @Override
    protected void setup() {
        System.out.println("MasterAgent " + getLocalName() + " started.");

        // Add behavior to create node agents
        addBehaviour(new CreateNodeAgentsBehaviour());
    }

    private class CreateNodeAgentsBehaviour extends OneShotBehaviour {
        @Override
        public void action() {
            // Get the main container directly
            AgentContainer container = getContainerController();

            try {
                // Create and start receiverAgent in the main container
                Object[] receiverArgs = new Object[] {"receiver"};
                AgentController receiverAgent = container.createNewAgent("receiverAgent", NodeAgent.class.getName(), receiverArgs);
                receiverAgent.start();
                System.out.println("receiverAgent started.");

                // Create and start senderAgent in the main container
                Object[] senderArgs = new Object[] {"sender"};
                AgentController senderAgent = container.createNewAgent("senderAgent", NodeAgent.class.getName(), senderArgs);
                senderAgent.start();
                System.out.println("senderAgent started.");

                // Create and start redundancyAgent in the main container
                Object[] redundancyArgs = new Object[] {"redundancy"};
                AgentController redundancyAgent = container.createNewAgent("redundancyAgent", NodeAgent.class.getName(), redundancyArgs);
                redundancyAgent.start();
                System.out.println("redundancyAgent started.");
                
            } catch (StaleProxyException e) {
                e.printStackTrace();
            }
        }
    }
}
