import subprocess
import time
import os
import signal
import sys

def activate_virtual_env():
    venv_path = r"C:/Users/LntEle28/Desktop/L&T Project/LT/Scripts"
    os.environ["VIRTUAL_ENV"] = venv_path
    os.environ["PATH"] = f"{venv_path};{os.environ['PATH']}"
    os.environ["PYTHONHOME"] = ""

def terminate_process(process, name):
    if process and process.poll() is None:  # Check if process is running
        print(f"Terminating {name}...")
        process.terminate()
        try:
            process.wait(timeout=5)  # Wait for the process to terminate gracefully
            print(f"{name} terminated.")
        except subprocess.TimeoutExpired:
            print(f"{name} did not terminate in time. Killing it forcefully...")
            process.kill()

def handle_termination(signum, frame):
    print("\nTermination signal received. Cleaning up...")
    terminate_process(fastapi_process, "FastAPI")
    terminate_process(simulation_process, "Simulation script")
    terminate_process(streamlit_a_process, "Streamlit Sub_A_V1")
    terminate_process(streamlit_b_process, "Streamlit Sub_B_V1")
    print("All processes terminated. Exiting program.")
    sys.exit(0)

def launch_processes():
    global fastapi_process, simulation_process, streamlit_a_process, streamlit_b_process
    try:
        # Register signal handlers for graceful termination
        signal.signal(signal.SIGINT, handle_termination)
        signal.signal(signal.SIGTERM, handle_termination)

        activate_virtual_env()

        # 1. Launch FastAPI
        print("Launching FastAPI...")
        fastapi_process = subprocess.Popen(
            ["uvicorn", "message_store:app", "--reload"], 
            cwd=r"C:/Users/LntEle28/Desktop/L&T Project/Communication",
            shell=True
        )
        time.sleep(5)

        # 2. Launch simulation.py
        print("Launching simulation script...")
        simulation_process = subprocess.Popen(
            ["python", "./simulation.py"], 
            cwd=r"C:/Users/LntEle28/Desktop/L&T Project/Simulation",
            shell=True
        )
        time.sleep(15)

        # 3. Launch Streamlit Sub_A_V1.py
        print("Launching Streamlit Sub_A_V1...")
        streamlit_a_process = subprocess.Popen(
            ["streamlit", "run", "./Sub_A_V1.py"], 
            cwd=r"C:/Users/LntEle28/Desktop/L&T Project",
            shell=True
        )
        time.sleep(5)

        # 4. Launch Streamlit Sub_B_V1.py
        print("Launching Streamlit Sub_B_V1...")
        streamlit_b_process = subprocess.Popen(
            ["streamlit", "run", "./Sub_B_V1.py"], 
            cwd=r"C:/Users/LntEle28/Desktop/L&T Project",
            shell=True
        )

        print("All processes launched successfully. Press Ctrl+C to terminate.")
        
        # Keep the script running until terminated
        while True:
            time.sleep(1)

    except Exception as e:
        print(f"An error occurred: {e}")
        handle_termination(None, None)

if __name__ == "__main__":
    # Initialize process variables
    fastapi_process = None
    simulation_process = None
    streamlit_a_process = None
    streamlit_b_process = None
    launch_processes()