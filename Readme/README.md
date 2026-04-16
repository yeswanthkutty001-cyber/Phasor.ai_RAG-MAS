<p align="center">
  <img src="assests/logo.jpg" alt="Logo" width="500"/>
</p>

# ⚡ _L&T Substation Stats Dashboard_

## Team Details:

<table border="1">
  <thead>
    <tr>
      <th>Role</th>
      <th>Name</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td>Team Lead</td>
      <td>Prithvi Ragavendiran R</td>
    </tr>
    <tr>
      <td>Team Member</td>
      <td>Taarun B</td>
    </tr>
    <tr>
      <td>Team Member</td>
      <td>Yeswanth T S</td>
    </tr>
    <tr>
      <td>Team Member</td>
      <td>Prajen S K</td>
    </tr>
  </tbody>
</table>

<p style="margin-bottom: 4em;"></p>
<p></p>

---

## 🌟 _Overview_

The **L&T Substation Stats Dashboard** is a robust, data-driven application designed to monitor, analyze, and optimize electrical substations. By leveraging real-time data processing, advanced machine learning models, and interactive dashboards, this tool empowers users to:

- Visualize substation performance in real-time.
- Diagnose faults quickly and accurately.
- Forecast load to optimize resource allocation.
- Assess the overall health of the electrical system.
- Enable seamless communication between multiple substations.

---

## 🚀 _Features_

- **Real-Time Monitoring:** Get live updates on substation operations.
- **Fault Diagnostics:** Identify and troubleshoot issues in the system.
- **Load Forecasting:** Predict future energy demands with accuracy.
- **System Health Assessment:** Gain insights into equipment and system status.
- **Interactive Visualization:** Explore intuitive dashboards for data-driven decisions.
- **Machine Learning-Based Predictions:** Enhance efficiency with AI-powered insights.
- **Inter-Substation Communication:** Enable smooth data flow across multiple substations.

---

## 📈 _Prerequisites_

- Python 3.10+
- Apache Cassandra (Docker recommended)
- Visual Studio Code (optional, recommended)
- Docker (for running Cassandra)
- Jupyter Notebook (for model retraining)

---

## 🛠️ _Installation_

### Step 1: _Extract the Zip File Contents_

```bash
# Extract the provided zip file
```

### Step 2: _Set Up Virtual Environment_

```bash
# Create virtual environment
python -m venv LT
```

```bash
# Activate virtual environment
# On Windows
LT\Scripts\activate
# On Unix or MacOS
source LT/bin/activate
```

### Step 3: _Install Dependencies_

```bash
pip install -r requirements.txt
```

### Step 4: _Database Setup_

1. Set up Cassandra (Docker recommended):

```bash
# Pull the Cassandra image
docker pull cassandra:latest

# Run Cassandra container
docker run -d --name cassandra -p 9042:9042 cassandra:latest

# Wait for Cassandra to fully start (usually takes 1-2 minutes)
```

2. Verify Cassandra is running:

```bash
# Check container status
docker ps

# Optional: Check Cassandra logs
docker logs cassandra
```

3. Create the required keyspace and tables using the queries in `database/query.txt`

Note: If you're using a local Cassandra installation instead of Docker, ensure it's running on port 9042.

### Step 5: _Running the Application_

1. Start the simulation:

```bash
python simulation.py
```

2. Start the FastAPI message store:

```bash
uvicorn message_store:app --reload
```

3. Launch Substation A dashboard:

```bash
streamlit run sub_A_V1.py
```

4. Launch Substation B dashboard:

```bash
streamlit run sub_B_V1.py
```

---

## 🔂 _Project Structure_

### _Core Files_

- **`Sub_A_V1.py` & `Sub_B_V1.py`:** Streamlit applications serving as the main dashboards for Substations A and B. They provide real-time insights, fault diagnostics, and load management.
- **`Sub_A_data_V1.py` & `Sub_B_data_V1.py`:** Data handling modules that fetch, process, and structure information for Substations A and B.
- **`config.py`:** Houses configuration settings, including database and application parameters.
- **`requirements.txt`:** Lists all Python dependencies required for running the application.

### _Directories_

#### `.streamlit/`

- **`config.toml`:** Configuration settings for Streamlit, such as theme and server options.

#### `assets/`

- **Purpose:** Contains visual assets for the dashboards, including animations and graphics.
- **Key Files:**
  - `SUB-A.gif`, `SUB-A-F.gif`: Visualization assets for Substation A.
  - `SUB-B.gif`, `SUB-B-F.gif`: Visualization assets for Substation B.

#### `Communication/`

- **`message_store.py`:** Implements the FastAPI backend for inter-substation communication and data exchange.

#### `Components/`

- **`load.py`:** Provides POC level Interface for Load Shedding.
- **`resolver.py`:** Implements the websocket data server for inter-agent communication, data exchange and to resolve conditions.

#### `database/`

- **Purpose:** Database setup and maintenance.
- **Key Files:**
  - `query.txt`: Contains the necessary queries for setting up Cassandra keyspaces and tables.
  - `truncate.py`: Utility script for clearing the database.

#### `model/`

- **Purpose:** Machine learning models and training data.
- **Key Files:**
  - `fault_classifier_model.pkl`: Pretrained model for fault classification.
  - `load_forecasting.pkl`: Model for predicting future energy demands.
  - `fault_sequence_data.csv`: Dataset used for fault classification.
  - `load_data.csv`: Historical data for load forecasting.
  - `model_retrain.ipynb`: Jupyter Notebook for retraining models with new data.

#### `Simulation/`

- **Purpose:** Files for simulating substation performance and operations.
- **Key Files:**
  - `i9.dss`: OpenDSS file for substation simulation.
  - `simulation.py`: Script to simulate substation behavior and generate test data.

<p style="margin-bottom: 1.5em;"></p>
<p></p>

#### `utils/`

- **Purpose:** Auxiliary tools and utilities.
- **Key Files:**
  - `CalibrationCounter.py`: Tracks calibration metrics.
  - `harmonic_guide.py`: Assists in analyzing harmonic distortions.
  - `llm_report.py`: Generates reports using AI language models.
  - `popup_messages.py`: Manages UI notifications.
  - `system_prompt.txt`: Contains customizable prompts for AI-generated reports.

#### `Versions/`

- **Purpose:** Stores different iterations of the application.
- **Key Versions:**
  - **Hardcoded Version:** For testing with static data.
  - **Previous Stable Version:** Last stable release.
  - **Previous Version:** Earlier development iteration.

---

## 💡 _Additional Features_

### _Hardcoded Version (Testing Without Database)_

1. Replace the main application files with those in the `Versions/Hardcoded Version` directory.
2. Run the application as usual.

### _Database Management_

- Use `truncate.py` to clear database tables and reset data:

```bash
python truncate.py
```

### _Model Retraining_

- Open `model_retrain.ipynb` in Jupyter Notebook to update machine learning models with new datasets.


### _Report Customization_

- Edit `utils/system_prompt.txt` to modify the parameters and format of AI-generated reports.

---

## 🛡️ _Troubleshooting_

- **Cassandra Issues:** Ensure the Cassandra container is running (`docker ps`) and accessible on port 9042. Use logs (`docker logs cassandra`) to debug issues.
- **Dependency Errors:** Verify all required Python packages are installed: `pip install -r requirements.txt`.
- **Database Setup:** Confirm the database schema matches `database/query.txt`.
- **File Paths:** Ensure paths in configuration files are correctly set.

---

## 📢 _Support_

For technical assistance, contact:

**Prithvi Ragavendiran R**  
📧 [jofraarcher04@gmail.com](mailto:jofraarcher04@gmail.com)

---
