# Phasor.ai
### Resilient and Adaptive Grid Control using Multi-Agent Systems (RAG-MAS)

A multi-agent, real-time monitoring and analytics platform for electrical substations, built for L&T. The system integrates OpenDSS-based power grid simulation, JADE multi-agent communication, Apache Cassandra time-series storage, and Streamlit dashboards to enable live substation oversight, fault diagnostics, and AI-driven load forecasting.



## Table of Contents

- [Overview](#overview)
- [Architecture](#architecture)
- [Features](#features)
- [Prerequisites](#prerequisites)
- [Project Structure](#project-structure)
- [Installation](#installation)
- [Running the Application](#running-the-application)
- [Database Reference](#database-reference)
- [Agent System](#agent-system)
- [Machine Learning Models](#machine-learning-models)
- [Troubleshooting](#troubleshooting)
- [Team](#team)



## Overview

The L&T Substation Stats Dashboard simulates and monitors an IEEE 9-Bus power system, distributing real-time electrical data across two substation dashboards (Substation A and Substation B). A JADE-based multi-agent system handles inter-substation coordination, fault detection, and resolution, while machine learning models provide fault classification and load forecasting. All simulation data is persisted in an Apache Cassandra database.



## Architecture

The system is composed of four concurrently running layers:

1. **Simulation Layer** — `simulation.py` drives an OpenDSS IEEE 9-Bus model, generating real-time electrical parameters and broadcasting them over WebSocket (ports 8765 and 8766).
2. **Communication Layer** — A FastAPI service (`message_store.py`) manages inter-substation message passing and logging.
3. **Dashboard Layer** — Two Streamlit applications (`Sub_A_V1.py`, `Sub_B_V1.py`) render live data, fault diagnostics, and ML predictions.
4. **Agent Layer** — A JADE multi-agent system (Java) running `MasterAgent` and `NodeAgent` performs distributed fault coordination, load management, and state estimation.

Data flows from the simulation into Cassandra and simultaneously to the dashboards via WebSocket. Agents communicate with the simulation resolver over WebSocket and with each other through JADE's internal messaging.



## Features

- Real-time monitoring of bus, line, generator, transformer, load, capacitor, and reactor parameters
- Fault classification using a pretrained SVM model (`fault_classifier_model.pkl`)
- Load forecasting using a pretrained model (`load_forecasting.pkl`)
- AI-generated diagnostic reports via configurable LLM prompts (`utils/system_prompt.txt`)
- Inter-substation coordination via JADE agents over WebSocket
- DAG-based network graph formation using Delaunay Triangulation and Gabriel Graph reduction
- Harmonic distortion analysis and calibration tracking utilities
- Simulation log management with automatic pre-run clearing
- Hardcoded (database-free) mode for offline testing
- One-click launch via `RAG-MAS Application.exe` (Windows)
- Model retraining support via Jupyter Notebook



![Dashboard](Images/Dashboard.png)

## Prerequisites

### Python Environment

- Python 3.9 or higher
- All dependencies listed in `requirements.txt`

### Java Environment

- Eclipse IDE for Java Developers
- JDK 21 (ensure `JAVA_HOME` is set and added to `PATH`)
- JavaFX SDK 21 (available at [gluonhq.com](https://gluonhq.com/products/javafx/) or bundled in the `Agents` directory)

### Database

- Apache Cassandra
  - Linux: latest version via official Debian packages
  - Windows: Cassandra 4 (last Windows-supported release)
  - Docker alternative: `docker run -d --name cassandra -p 9042:9042 cassandra:latest`

### Optional

- Docker (for Cassandra)
- Visual Studio Code (recommended for Python development)
- Jupyter Notebook (for model retraining)



## Project Structure

```
L&T Substation Stats Dashboard/
│
├── Sub_A_V1.py                  # Streamlit dashboard for Substation A
├── Sub_B_V1.py                  # Streamlit dashboard for Substation B
├── Sub_A_data_V1.py             # Data handling module for Substation A
├── Sub_B_data_V1.py             # Data handling module for Substation B
├── config.py                    # Application and database configuration
├── requirements.txt             # Python dependencies
├── App.py                       # Launcher script (used to build the .exe)
│
├── .streamlit/
│   └── config.toml              # Streamlit theme and server settings
│
├── Agents/
│   ├── MasterAgent.java         # JADE master agent
│   ├── NodeAgent.java           # JADE node agent
│   ├── Visualization.java       # JavaFX visualization for agent graph
│   ├── WebSocketJavaClient.java # WebSocket client for agent-simulation communication
│   ├── Jar Files/               # External Java libraries (JADE, Jackson, WebSocket, etc.)
│   └── openjfx-21.0.5_windows-x64_bin-sdk/
│       └── javafx-sdk-21.0.5/lib/
│
├── Communication/
│   └── message_store.py         # FastAPI backend for inter-substation messaging
│
├── Components/
│   ├── load.py                  # POC interface for load shedding
│   └── resolver.py              # WebSocket server for inter-agent data exchange and fault resolution
│
├── database/
│   ├── query.txt                # CQL queries to create keyspace and all 11 tables
│   └── truncate.py              # Utility to clear all database tables
│
├── model/
│   ├── fault_classifier_model.pkl  # Pretrained fault classification model
│   ├── load_forecasting.pkl        # Pretrained load forecasting model
│   ├── fault_sequence_data.csv     # Training data for fault classification
│   ├── load_data.csv               # Historical load data for forecasting
│   └── model_retrain.ipynb         # Jupyter Notebook for retraining models
│
├── Simulation/
│   ├── simulation.py            # OpenDSS simulation driver
│   ├── i9.dss                   # IEEE 9-Bus OpenDSS network file
│   └── Logs/
│       ├── Agents_log.txt       # Agent activity log
│       └── Simulation_log.txt   # Simulation event log
│
├── utils/
│   ├── CalibrationCounter.py    # Calibration metric tracking
│   ├── harmonic_guide.py        # Harmonic distortion analysis
│   ├── llm_report.py            # AI-generated diagnostic report utility
│   ├── popup_messages.py        # UI notification manager
│   └── system_prompt.txt        # Configurable prompt for AI report generation
│
├── assets/
│   ├── SUB-A.gif                # Normal state animation for Substation A
│   ├── SUB-A-F.gif              # Fault state animation for Substation A
│   ├── SUB-B.gif                # Normal state animation for Substation B
│   └── SUB-B-F.gif              # Fault state animation for Substation B
│
└── Versions/
    ├── Hardcoded Version/       # Static data version for testing without a database
    ├── Previous Stable Version/ # Last stable release
    └── Previous Version/        # Earlier development iteration
```



## Installation

### Step 1: Extract the Project

Extract the provided `L&T Substation Stats Dashboard.zip` to your working directory.

### Step 2: Set Up the Python Virtual Environment

```bash
# Create the virtual environment
python -m venv LT

# Activate it — Windows
LT\Scripts\activate

# Activate it — Linux / macOS
source LT/bin/activate
```

### Step 3: Install Python Dependencies

```bash
pip install -r requirements.txt
```

### Step 4: Set Up Cassandra

**Using Docker (recommended):**

```bash
docker pull cassandra:latest
docker run -d --name cassandra -p 9042:9042 cassandra:latest
# Wait 1–2 minutes for Cassandra to fully initialize
docker ps        # Confirm the container is running
docker logs cassandra   # Check logs if needed
```

**Using a local installation:**  
Ensure Cassandra is running and accessible on port 9042.

### Step 5: Initialize the Database

Open the CQL shell and execute all statements from `database/query.txt` to create the `i9` keyspace and all 11 tables.

```cql
-- Example
USE i9;
SELECT * FROM bus_data;
```

### Step 6: Set Up the Java Agent Project in Eclipse

1. Open Eclipse and create a new Java project named `L_T`.
2. Create a package named `demo`.
3. Copy `MasterAgent.java`, `NodeAgent.java`, `Visualization.java`, and `WebSocketJavaClient.java` into the `demo` package.
4. Go to `Project > Properties > Java Build Path > Libraries`.
5. Add all `.jar` files from the `Agents/Jar Files/` directory.
6. Add all `.jar` files from `Agents/openjfx-21.0.5_windows-x64_bin-sdk/javafx-sdk-21.0.5/lib/`.
7. Set the project's Java and compiler version to JDK 21.



## Running the Application

### Method 1: One-Click Launch (Windows, Recommended)

Execute `RAG-MAS Application.exe`. This automatically starts all four Python processes. Then launch the JADE agents from Eclipse as described below.

### Method 2: Manual Launch (All Platforms)

Open four separate terminals in the project directory with the virtual environment activated.

**Terminal 1 — FastAPI Message Store:**

```bash
uvicorn message_store:app --reload --port 8000
```

**Terminal 2 — OpenDSS Simulation:**

```bash
python simulation.py
```

**Terminal 3 — Substation A Dashboard:**

```bash
streamlit run Sub_A_V1.py
```

**Terminal 4 — Substation B Dashboard:**

```bash
streamlit run Sub_B_V1.py
```

> Ensure ports **8765** and **8766** are free before starting. These are used for WebSocket communication between the simulation and dashboards.

### Launching the JADE Agents

Once all Python processes are running:

1. In Eclipse, navigate to `Run > Run Configurations > Arguments > Program Arguments`.
2. Set the program arguments to:
   ```
   -gui -agents MasterAgent:demo.MasterAgent
   ```
3. Click **Run**. The `MasterAgent` will launch the JADE GUI, and `NodeAgent` instances will connect automatically.




![Faults](Images/Faults.png)

![Faults2](Images/Faults2.png)

![Fault_Engaged](Images/Fault_Engaged.png)



## Database Reference

All data is stored under the `i9` keyspace in Apache Cassandra.

| Table | Description |
|---|---|
| `bus_data` | Electrical parameters for all 9 buses |
| `line_data` | Parameters for all 6 line objects |
| `circuit_data` | Overall circuit parameters of the grid |
| `generator_data` | Parameters for all 3 generators |
| `transformer_data` | Parameters for all 3 transformers |
| `load_data` | Parameters for all 3 load objects |
| `capacitor_data` | Capacitor parameters added during reactive overload faults |
| `reactor_data` | Reactor parameters for real overload fault scenarios |
| `misc_data` | Extra elements added to simulate non-standard fault conditions |
| `communication_logs` | Full log of all agent-simulation messages |
| `sequence_logs` | Heartbeat and sequence tracking between agents |

**Useful CQL queries:**

```cql
USE i9;

-- View all rows in a table
SELECT * FROM bus_data;

-- Query a specific object by primary key
SELECT * FROM line_data WHERE line_id='line4_5';
```

To reset the database between runs:

```bash
python database/truncate.py
```



![Cassandra_Database](Images/Cassandra_Database.png)

![Cassandra_Database2](Images/Cassandra_Database2.png)

## Agent System

The JADE multi-agent system handles distributed decision-making across the power grid. Key use cases:

- **Load Redistribution** — The Load Management Agent (LMA) forecasts load via SVM, coordinates with Zone Management Agents (ZMAs), and issues commands to IEDs through Protocol Data Controllers (PDCs).
- **Load Shedding** — The Substation Monitoring Agent (SMA) identifies instability; the Load Shedding Agent (LSA) calculates optimal shedding and dispatches commands to PDCs.
- **Grid Stability Monitoring** — PMUs feed real-time data to the SMA, which runs Weighted Least Squares (WLS) state estimation and SVM-based stability prediction.
- **Inter-Zone Coordination** — Sub-Zone Management Agents (S-ZMAs) report to a Central ZMA (C-ZMA) for cross-zone load and resource balancing.

Network topology is constructed dynamically using a DAG formation algorithm: Delaunay Triangulation produces an initial connected graph, Gabriel Graph filtering removes redundant edges, and direction assignment based on node coordinate sums produces an acyclic directed structure.

Agent activity is logged to `Simulation/Logs/Agents_log.txt`. Logs are cleared automatically at the start of each run; copy them elsewhere to preserve them.



## Machine Learning Models

| Model | File | Purpose |
|---|---|---|
| Fault Classifier | `model/fault_classifier_model.pkl` | Classifies fault types from sequence data |
| Load Forecaster | `model/load_forecasting.pkl` | Predicts future energy demands |

To retrain models with updated data, open `model/model_retrain.ipynb` in Jupyter Notebook and follow the instructions within.

AI-generated diagnostic reports are produced by `utils/llm_report.py`. The report format and parameters can be customized by editing `utils/system_prompt.txt`.



## Demo Videos

All project demonstration videos can be accessed through the following shared folder:

[Demo Videos](https://drive.google.com/drive/folders/1549tfh3rCYsAjWWqjRALwMLG0WafLUP8?usp=sharing)


## Troubleshooting

**Cassandra not connecting**  
Verify the container or service is running (`docker ps`) and listening on port 9042 (`docker logs cassandra`). Confirm the keyspace and tables were created from `database/query.txt`.

**WebSocket communication failures**  
Confirm ports 8765 and 8766 are not in use by another process before starting the simulation.

**Python dependency errors**  
Re-run `pip install -r requirements.txt` inside the activated virtual environment.

**JADE agents failing to start**  
Ensure the Python simulation scripts are fully running before launching the MasterAgent from Eclipse.

**Database schema mismatch**  
Drop and recreate all tables using `database/query.txt` and reset the data with `python database/truncate.py`.

**Testing without Cassandra**  
Replace the main application files with those in `Versions/Hardcoded Version/` and run the application normally. No database connection is required in this mode.

## Impact

* Reduces blackout risks through adaptive protection
* Minimizes unnecessary load shedding
* Enables self-healing grid behavior
* Scalable for future smart grid expansion

## Disclaimer

This project was developed as part of an internship at L&T - Power Transmission & Distribution.


© 2024–2025 Larsen & Toubro - Power Transmission & Distribution
