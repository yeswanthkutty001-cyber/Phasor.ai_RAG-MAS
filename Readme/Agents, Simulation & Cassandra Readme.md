# **L&T Substation Stats Dashboard: Comprehensive Setup and Execution Guide**  

This document provides a step-by-step guide to set up, execute, and manage the **L&T Substation Stats Dashboard** project. It includes instructions for agent setup, simulation setup, Cassandra database configuration, and log management. Follow the steps sequentially to ensure smooth execution.  

---

## **Prerequisites**

### **1. Software Requirements**
- **Eclipse IDE for Java Developers**  
  Download from [https://www.eclipse.org/downloads/](https://www.eclipse.org/downloads/).

- **Java Development Kit (JDK) 21**  
  Download and install JDK 21 from [https://www.oracle.com/java/technologies/javase/jdk21-archive-downloads.html](https://www.oracle.com/java/technologies/javase/jdk21-archive-downloads.html).  
  Ensure the following:  
  - `JAVA_HOME` is correctly set.  
  - The `PATH` environment variable includes the JDK path.  
  - Set Eclipse’s default Java and Compiler version to JDK 21.

- **JavaFX 21 SDK**  
  Download from [https://gluonhq.com/products/javafx/](https://gluonhq.com/products/javafx/). Alternatively, use the pre-extracted JavaFX SDK provided in the project under:  
  `L&T Substation Stats Dashboard\Agents\openjfx-21.0.5_windows-x64_bin-sdk`.

- **Python Environment**  
  Ensure Python 3.9+ is installed.  
  Install required Python packages using the provided `requirements.txt` file.

- **Cassandra Database**  
  Install Cassandra for storing simulation data and logs.  
  - **Linux**: Install the latest version.  
  - **Windows**: Install Cassandra 4, which supports Windows.  

---

## **File Structure**

Extract the provided project zip file (`L&T Substation Stats Dashboard.zip`). The extracted file structure should resemble the following:  

```
L&T Substation Stats Dashboard/
├── Agents/
│   ├── MasterAgent.java
│   ├── NodeAgent.java
│   ├── Visualization.java
│   ├── WebSocketJavaClient.java
│   ├── Jar Files/
│   │   ├── gson-2.11.0.jar
│   │   ├── jackson-annotations-2.13.2.jar
│   │   ├── jackson-core-2.13.3.jar
│   │   ├── jackson-databind-2.13.3.jar
│   │   ├── jade.jar
│   │   ├── Java-WebSocket-1.5.6.jar
│   │   ├── javax.websocket-api-1.1.jar
│   │   ├── json-20140107.jar
│   │   ├── jts-core-1.19.0.jar
│   │   ├── slf4j-api-1.7.32.jar
│   │   └── slf4j-simple-1.7.32.jar
│   └── openjfx-21.0.5_windows-x64_bin-sdk/
│       └── javafx-sdk-21.0.5/
│           └── lib/
│               ├── javafx.base.jar
│               ├── javafx.controls.jar
│               ├── javafx.fxml.jar
│               ├── javafx.graphics.jar
│               ├── javafx.media.jar
│               ├── javafx.swing.jar
│               ├── javafx.web.jar
│               └── javafx-swt.jar
├── Simulation/
│   ├── simulation.py
│   ├── Logs/
│   │   ├── Agents_log.txt
│   │   └── Simulation_log.txt
├── Database/
│   ├── query.txt
└── RAG-MAS Application.exe
```  

---

## **Setup Instructions**  

### **1. Eclipse Project Setup**

#### **Step 1: Create a New Java Project**
1. Open Eclipse IDE.  
2. Navigate to `File -> New -> Java Project`.  
3. Name the project `L_T`.  

#### **Step 2: Import Agent Files**
1. Extract the `Agents` folder from the project.  
2. Create a package named `demo` within the Eclipse project.  
3. Copy the following `.java` files into the `demo` package:  
   - `MasterAgent.java`  
   - `NodeAgent.java`  
   - `Visualization.java`  
   - `WebSocketJavaClient.java`  

#### **Step 3: Configure JavaFX and External Libraries**
1. Go to `Project -> Properties -> Java Build Path -> Libraries`.  
2. Add external JAR files:  
   - From `Jar Files` folder: Add all `.jar` files.  
   - From `JavaFX lib` folder: Add all `.jar` files located under `javafx-sdk-21.0.5/lib`.  

---

### **2. Running the Agents**

#### **MasterAgent Setup**
1. Configure the `MasterAgent` to run in Eclipse:  
   - Navigate to `Run -> Run Configurations -> Arguments -> Program Arguments`.  
   - Set the program arguments as:  
     ```
     -gui -agents MasterAgent:demo.MasterAgent
     ```
2. Ensure the simulation scripts and Cassandra database are running before launching the `MasterAgent`.  

#### **Running Node Agents**
1. Once the `MasterAgent` is running, additional agents (`NodeAgent`) will communicate automatically.  

---

## **Simulation Setup**

The project provides two methods to execute the simulation:  

### **Method 1: Simplified Execution (Recommended)**  
1. Execute the **`RAG-MAS Application.exe`** file.  
2. Launch the agents using Eclipse as explained earlier.  

This method automates the execution of all simulation scripts.  
---

## **Cassandra Database Setup**

### **Step 1: Install and Configure Cassandra**
1. Install Cassandra based on your operating system.  

### **Step 2: Create Keyspace and Tables**
1. Open the Cassandra Query Language (CQL) Shell.  
2. Execute the commands from `Database/query.txt` to create the `i9` keyspace and the following tables:  

   | Table Name         | Description                                                                 |
   |--------------------|-----------------------------------------------------------------------------|
   | `bus_data`         | Stores electrical parameters for 9 buses in the IEEE 9-Bus System.         |
   | `line_data`        | Stores parameters for 6 line objects.                                      |
   | `circuit_data`     | Stores overall circuit parameters.                                         |
   | `generator_data`   | Stores parameters for 3 generators.                                        |
   | `transformer_data` | Stores parameters for 3 transformers.                                      |
   | `load_data`        | Stores parameters for 3 loads.                                             |
   | `capacitor_data`   | Stores capacitor parameters added during reactive overload faults.         |
   | `reactor_data`     | Stores reactor parameters for real overload fault scenarios.               |
   | `misc_data`        | Stores additional objects for fault scenarios (e.g., extra loads).         |
   | `communication_logs` | Logs all agent-simulation communication.                                 |
   | `sequence_logs`    | Tracks sequence and heartbeat communication between agents.                |

---

## **Log Management**

### **Log Files**
- **Agents_log.txt**: Logs all agent activities.  
- **Simulation_log.txt**: Logs all simulation-related events.  

### **Location**
```
L&T Substation Stats Dashboard\Simulation\Logs
```

### **Notes**
- Logs are automatically cleared before each new simulation run.  
- Save logs to a separate location if needed for future reference.  

---

## **Contact Information**

For assistance, please contact:  

- **T S Yeswanth**: [tsyeswanth.eee2022@citchennai.net](mailto:tsyeswanth.eee2022@citchennai.net)  
- **Prajen SK**: [prajensk.eee2022@citchennai.net](mailto:prajensk.eee2022@citchennai.net)  

--- 

By following this guide, you can successfully set up, execute, and monitor the **L&T Substation Stats Dashboard** project. Ensure all prerequisites are met and configurations are correctly set to avoid errors.