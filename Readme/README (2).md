# README: How to Create an Executable .exe Application

## 📌 Step 1: Install PyInstaller
Before proceeding, ensure that **PyInstaller** is installed. If not, install it using:
```sh
pip install pyinstaller
```

## 📌 Step 2: Update Paths When Moving the Project
If you move the project to a new directory, update the following:
- **Virtual Environment Path** in `App.py`
- **Working Directory Paths** in subprocess calls

### 🔹 Changes Needed in `App.py`
Locate the `activate_virtual_env()` function and update these lines:
```python
def activate_virtual_env():
    venv_path = r"C:/New/Path/To/Project/LT/Scripts"  # Update this path
    os.environ["VIRTUAL_ENV"] = venv_path
    os.environ["PATH"] = f"{venv_path};{os.environ['PATH']}"
    os.environ["PYTHONHOME"] = r"C:/New/Path/To/Project/LT"  # Update this path
```

Also, update `cwd` paths in the `subprocess.Popen()` calls:
```python
fastapi_process = subprocess.Popen(
    ["uvicorn", "message_store:app", "--reload"],
    cwd=r"C:/New/Path/To/Project/Communication",  # Update this path
    shell=True
)
```

Ensure **all paths in the script match the new project directory**.

---

## 📌 Step 3: Convert Python Script to Executable
Now, open **Command Prompt (cmd)** and navigate to the project directory:
```sh
cd "C:/New/Path/To/Project"
```
Run the following command to create an executable with an icon:
```sh
pyinstaller --onefile --icon=Icon.ico App.py
```
- `--onefile`: Packages everything into a single `.exe` file.
- `--icon=Icon.ico`: Uses `Icon.ico` as the executable's icon.
- `App.py`: The main script to be converted.

Once completed, the `dist` folder will contain `App.exe`.

---

## 📌 Step 4: Move the Executable to a Usable Location
After the build is complete, move the executable from:
```sh
C:/New/Path/To/Project/dist/App.exe
```
To:
```sh
C:/New/Path/To/Project/App.exe
```

---

## 📌 Step 5: Create a Desktop Shortcut Named "RAG-MAS"
1. **Navigate to the App.exe location**:
   - Open `File Explorer` and go to `C:/New/Path/To/Project/`.
2. **Right-click on `App.exe` → Select "Create Shortcut"**.
3. **Rename the Shortcut to `RAG-MAS`**.
4. **Move the shortcut to the Desktop**:
   - Copy the shortcut and paste it into:  
     ```sh
     C:/Users/<YourUsername>/Desktop/
     ```
5. **(Optional) Change the Icon**:
   - Right-click on the shortcut → Select `Properties`.
   - Click `Change Icon...` → Browse and select `Icon.ico`.
   - Click `Apply` and `OK`.

Now, you can run your project by simply clicking the **"RAG-MAS"** shortcut on your Desktop. 🚀

---


