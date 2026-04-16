# Simulation Readme  

## **Running the L&T Substation Stats Dashboard Simulation**  

The project can be run using two methods. Follow the steps below based on your preferred method.  

---

## **First Method: Simplified Execution with `RAG-MAS.exe`**  

1. Execute the **`RAG-MAS Application.exe`** file.  
   - This will automatically launch all 4 sub-Python scripts required for the simulation.  
2. Launch the Agents using Eclipse.  
   - Refer to the **Agents Readme** for detailed instructions on how to set up and run the agents.  

This method is highly recommended for quick execution.  

---

## **Second Method: Running Python Files Individually**  

### **Step 1: Extract Files**  
1. Extract the **`L&T Substation Stats Dashboard`** zip file.  

### **Step 2: Open the Folder in VS Code**  
1. Open the extracted folder in **Visual Studio Code**.  

### **Step 3: Activate Python Environment**  
1. Navigate to the directory:  
   ```powershell
   PS C:\Users\LntEle27\Desktop\L&T Substation Stats Dashboard\L&T Substation Stats Dashboard> 
   ```
2. Activate the Python environment using the command:  
   ```powershell
   .\LT\Scripts\activate
   ```  

### **Step 4: Create and Run Commands in Separate Terminals**  
1. Open **4 separate terminals** in VS Code and execute the following commands:  

#### **Terminal 1: Run FastAPI**  
```powershell
uvicorn message_store:app --reload --port 8000
```  

#### **Terminal 2: Run OpenDSS Simulation**  
```powershell
python .\simulation.py
```  

#### **Terminal 3: Run Substation A Dashboard**  
```powershell
streamlit run .\Sub_A_V1.py
```  

#### **Terminal 4: Run Substation B Dashboard**  
```powershell
streamlit run .\Sub_B_V1.py
```  

**Note:** Ensure that **Cassandra** is running and all the Python modules listed in `requirements.txt` are installed in the environment before executing the above scripts.  

### **Step 5: Launch the Agents**  
1. Once all the scripts are running, proceed to launch the Agents via Eclipse.  
   - Refer to the **Agents Readme File** for detailed instructions.  

---

## **Notes**  
1. **First Method** simplifies the process of running 4 different terminals into a single executable application for ease of use.  
2. Ensure all pre-requisites like **Cassandra** and required Python modules are installed to avoid errors. 
3. **Ensure no other process is using Port 8765 and Port 8766**, as these ports should be actively free for WebSocket Communication between the Simulation Scripts and Substation A & B Dashboards. 

By following these steps, the entire project will run, providing real-time visual updates to the Communication Dashboard and storing data in the Cassandra database.  