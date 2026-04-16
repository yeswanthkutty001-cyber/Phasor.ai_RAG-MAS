# Cassandra Database Setup and Querying Guide

## Running Cassandra Database

### Step 1: Install Cassandra
- **Linux**: Install the latest version of Cassandra using the official Debian packages from the website: [Cassandra Installation Guide](https://cassandra.apache.org/doc/stable/cassandra/getting_started/installing.html).  
- **Windows**: Use Cassandra 4, which is an older but Windows-supported version.

---

### Step 2: Extract Project Files
- Extract the `L&T Substation Stats Dashboard` zip file.

---

### Step 3: Extract Query File
- Navigate to the `Database` folder and extract the `query.txt` file.

---

### Step 4: Run CQL Shell
- Open the Cassandra Query Language (CQL) Shell.  
- Execute the commands from the `query.txt` file to create the keyspace and 11 tables.

---

## Tables and Their Descriptions

### Keyspace: `i9`

1. **bus_data**  
   Stores electrical parameters for all 9 buses in the IEEE 9-Bus System.

2. **line_data**  
   Stores electrical parameters for all 6 line objects in the IEEE 9-Bus System.

3. **circuit_data**  
   Stores overall circuit parameters of the IEEE 9-Bus System grid.

4. **generator_data**  
   Stores electrical parameters for all 3 generator objects in the IEEE 9-Bus System.

5. **transformer_data**  
   Stores electrical parameters for all 3 transformer objects in the IEEE 9-Bus System.

6. **load_data**  
   Stores electrical parameters for all 3 load objects in the IEEE 9-Bus System.

7. **capacitor_data**  
   Stores electrical parameters for capacitor objects added during reactive overload fault scenarios.

8. **reactor_data**  
   Stores electrical parameters for reactor objects added during real overload fault conditions.  
   - *Note*: Capacitor and reactor objects are added only during specific fault scenarios.

9. **misc_data**  
   Stores additional elements added for grid fault scenarios, such as extra loads, capacitors, and reactors.  
   - *Note*: These elements are not part of the default IEEE 9-Bus System but are added to simulate faults realistically.

10. **communication_logs**  
    Logs all communication between agents and the simulation, such as graph formation, encrypted edges, fault generation, and resolution.  
    - *Note*: This table is helpful for handling data inconsistencies like duplicate or missing messages.

11. **sequence_logs**  
    Tracks sequence counts and heartbeat communication between different agents to identify message disorder or missing data.

---

## Querying Commands

### Viewing Data
1. **Switch to the keyspace**:  
   ```
   USE i9;
   ```
2. **View entire table**:  
   ```
   SELECT * FROM {table_name};
   ```
   Example:  
   ```
   SELECT * FROM bus_data;
   ```
3. **View specific object data**:  
   ```
   SELECT * FROM {table_name} WHERE {primary_key}='{object_id}';
   ```
   Example:  
   ```
   SELECT * FROM line_data WHERE line_id='line4_5';
   ```

---

### Notes:
- **Primary Key**: The first column in each table is the primary key (e.g., `bus_id` for `bus_data`, `reactor_id` for `reactor_data`). This key is used to query specific object data.  
- You can refer to the `query.txt` file for exact primary keys and table structures.

---

## Logging

### Location:
```
L&T Substation Stats Dashboard\L&T Substation Stats Dashboard\Simulation\Logs
```

### Log Files:
1. **`Agents_log.txt`**: Logs all agent actions, accessible even after simulation ends.  
2. **`Simulation_log.txt`**: Logs all simulation actions, accessible even after simulation ends.

### Log Management:
- **Automatic Clearing**: Log files are cleared before each new simulation run.  
- To preserve logs permanently, copy them to a different location before starting a new simulation.

---

## Important Notes
1. Ensure Cassandra is running before executing the simulation.  
2. Create all tables with exact naming conventions using the `query.txt` file.  
3. Ensure no other processes are using the ports required for WebSocket communication (Ports **8765** and **8766**). These must remain free for the simulation and dashboard communication.