# **Detailed Report on OpenDSS IEEE 9 Bus Simulation**  

## **1. Introduction**  
The IEEE 9-Bus system is a fundamental power system model used for studying load flow, stability, and fault analysis. OpenDSS (Open Distribution System Simulator) is an open-source software developed by EPRI for distribution system modeling and simulation. This report details the IEEE 9-Bus simulation setup in OpenDSS for analyzing power flow, transient stability, and dynamic system behavior.  

## **2. Objective**  
The objective of this simulation is to:  
- Analyze power flow and voltage stability in a 9-bus transmission network.  
- Model the system's response under dynamic conditions.  
- Understand the impact of loads, generators, transformers, and transmission lines on system performance.  

## **3. System Overview**  
The IEEE 9-Bus system consists of:  
- **3 Generators** (at Bus 1, Bus 2, and Bus 3)  
- **3 Transformers** (connecting generators to the transmission system)  
- **6 Transmission Lines** (interconnecting various buses)  
- **3 Loads** (at Bus 5, Bus 6, and Bus 8)  

## **4. OpenDSS Code Breakdown**  
### **4.1 Circuit and Frequency Settings**  
The simulation defines a circuit named `Gen1`, with a base frequency of **50 Hz** to align with standard power system operations.  

```dss
New Circuit.Gen1 Bus1=Bus1 BasekV=16.5 pu=1.04 Angle=0 Frequency=50 Phases=3 MVAsc3=192.0 MVAsc1=128.0 x1r1=17.0 x0r0=15.0  
Set DefaultBaseFrequency=50
```  

### **4.2 Generator Modeling**  
Three generators are connected at Bus 1, Bus 2, and Bus 3, each with different power ratings, impedances, and power factors.  

```dss
New Generator.Gen1 Bus1=Bus1 kv=16.5 kw=250.0 conn=wye kva=500.0 H=23.64 D=0.0 model=1 pf=0.85 Xdp=0.146 kvar=325  
New Generator.Gen2 Bus1=Bus2 kv=18.0 kw=150.0 conn=wye kva=500 H=6.4 D=1 model=1 pf=0.85 Xdp=0.245 kvar=375  
New Generator.Gen3 Bus1=Bus3 kv=13.8 kw=170.0 conn=wye kva=500 H=3.01 D=1 model=1 pf=0.85 Xdp=0.254 kvar=305  
```  

- **Power Factor (pf)**: 0.85 (indicating lagging reactive power consumption).  
- **Inertia Constant (H)**: Defines the generator's ability to resist frequency changes.  
- **Damping Factor (D)**: Helps stabilize the system.  
- **Xdp**: Subtransient reactance affecting fault current calculations.  

### **4.3 Transmission Line Parameters**  
Each transmission line is modeled using resistance (r), reactance (x), and capacitance (c).  

```dss
New LineCode.Line4_5 r1=0.0005 x1=0.0012 r0=0.0005 x0=0.0012 c1=0 c0=0 units=mi  
New Line.Line4_5 Bus1=Bus4 Bus2=Bus5 LineCode=Line4_5 Len=1.0 Units=mi  
```  

- **Resistance (r1, r0)**: Defines power loss in the line.  
- **Reactance (x1, x0)**: Determines impedance to current flow.  
- **Capacitance (c1, c0)**: Represents line charging effects.  

### **4.4 Transformer Modeling**  
Three transformers step up voltage from the generator buses to the transmission level of **230 kV**.  

```dss
New Transformer.T1 Phases=3 Windings=2 Buses=[Bus1, Bus4] kvs=[16.5, 230] kvas=[1000000, 100000] XHL=0.0281  
```  

- **Windings**: Two-winding transformers.  
- **kvs**: Primary and secondary voltage levels.  
- **XHL**: Reactance value defining voltage drop.  

### **4.5 Load Modeling**  
Three loads are connected at Bus 5, Bus 6, and Bus 8. These loads follow a daily variation profile.  

```dss
New LoadShape.BasicLoadShape npts=24 interval=1 mult=[1.0 0.8 0.7 ... 1.0]  
New Load.Load1 Bus1=Bus5 Phases=3 Conn=wye kV=230 kW=240 kvar=400 ~ Daily=BasicLoadShape  
```  

- **LoadShape**: Defines a 24-hour profile for dynamic analysis.  
- **kW & kvar**: Active and reactive power consumption.  

### **4.6 Simulation Execution**  
The simulation is set to **dynamic mode** with a **0.01s time step** for transient analysis.  

```dss
Set mode=dynamic stepsize=0.01  
CalcVoltageBases  
```  

- **Mode = dynamic**: Simulates transient behavior over time.  
- **Step Size**: Defines resolution for dynamic changes.  

## **5. Simulation Analysis**  
### **5.1 Load Flow Analysis**  
- Verifies **voltage stability** across all buses.  
- Ensures proper **power distribution** from generators to loads.  
- Identifies any **overloaded components**.  

### **5.2 Transient Stability**  
- Examines system response to sudden **load changes or faults**.  
- Determines frequency and voltage variations post-disturbance.  

### **5.3 Fault Analysis**  
- Introduces faults at various buses to observe **protective relays' performance**.  
- Evaluates system recovery under **short-circuit conditions**.  

## **6. Conclusion**  
The IEEE 9-Bus OpenDSS simulation provides an essential platform for analyzing **load flow, stability, and transient behavior** in a power system. The defined circuit allows real-time simulations to assess **network reliability and operational efficiency** under various conditions.  

This simulation is integrated with **substation HMI dashboards** in the L&T Substation Stats Dashboard project, facilitating real-time monitoring and decision-making in power system operations.  

---  
This report effectively links OpenDSS simulations to real-world **substation management and control**, supporting the **Smart Grid** functionalities in this project.