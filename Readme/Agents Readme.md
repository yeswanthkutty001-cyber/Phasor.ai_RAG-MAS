

## **L&T Substation Stats Dashboard: Agent Setup Instructions**

### **Prerequisites**
1. **Eclipse IDE for Java Developers**  
   Download from [https://www.eclipse.org/downloads/](https://www.eclipse.org/downloads/).

2. **Java Development Kit (JDK) 21**  
   Install JDK 21 from [https://www.oracle.com/java/technologies/javase/jdk21-archive-downloads.html](https://www.oracle.com/java/technologies/javase/jdk21-archive-downloads.html).  
   Ensure `JAVA_HOME` is set correctly and added to the system's PATH.
   Set Default Java & Compiler Version to JDK-21

3. **L&T Substation Stats Dashboard Project**  
   Download and extract the project zip file provided (`L&T Substation Stats Dashboard.zip`).

4. **JavaFX 21**  
   Download JavaFX SDK from [https://gluonhq.com/products/javafx/](https://gluonhq.com/products/javafx/).  
   Or Extract it from the path `L&T Substation Stats Dashboard\L&T Substation Stats Dashboard\Agents` for later use.

---

### **File Structure**
After extracting, the file structure should look like this:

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

```

---

### **Steps to Set Up and Run the Agents**

#### **1. Eclipse Project Setup**
1. Open Eclipse IDE.
2. Create a new Java project:
   - Go to `File -> New -> Java Project`.
   - Name the project `L_T`.
3. Extract the `Agents` folder for Java class files:
   - Create a package named `demo`.
   - Copy the following `.java` files into the package:
     - `MasterAgent.java`
     - `NodeAgent.java`
     - `Visualization.java`
     - `WebSocketJavaClient.java`

#### **2. Configure JavaFX Library**
1. Go to `Project -> Properties -> Java Build Path -> Libraries`.
2. Add the extracted JavaFX library:
   - Click `Add External JARs...`.
   - Select all `.jar` files from the `lib` folder of the extracted JavaFX SDK.
3. Also add all `.jar` files from the `Jar Files` folder.
     ```

#### **3. Run MasterAgent**
1. Configure the MasterAgent to run:
   - Go to `Run -> Run Configurations -> Arguments -> Program Arguments`.
   - Set the program arguments as:
     ```
     -gui -agents MasterAgent:demo.MasterAgent
     ```
2. Ensure the simulation (Python files) and Cassandra database are running before executing this step.

3. Click **Run**.

---

### **Contact**
For any issues or queries, please contact the below:

T S Yeswanth - tsyeswanth.eee2022@citchennai.net

Prajen SK - prajensk.eee2022@citchennai.net
