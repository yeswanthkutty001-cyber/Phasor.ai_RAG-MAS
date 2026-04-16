import os

# Define the mapping for parameters
parameter_mapping = {
    '0': 'VI',
    '1': 'P',
    '16': 'S'
}

# Variables for Fault and Location
Fault = "OC"  # You can change this value as needed
Location = "Trans3"  # This is a placeholder; adjust it based on the specific file or element

# Function to rename and move files
def rename_and_move_files(directory_path):
    target_folder = os.path.join(directory_path, f"{Fault} {Location}")
    
    # Create the target folder if it doesn't exist
    if not os.path.exists(target_folder):
        os.makedirs(target_folder)
    
    for filename in os.listdir(directory_path):
        if filename.startswith("Gen1_Mon_"):
            parts = filename.split('_')
            # Extract the base element name and parameter code
            parameter_code = parts[-2]

            # Determine the element name
            if "line" in filename:
                element_code = parts[2] + "_" + parts[3]  # Retain full element name, e.g., line4_5
                element = element_code.replace("line", "Line")
            elif "load" in filename:
                element_code = parts[2]  # Retain full element name, e.g., load8
                element = element_code.replace("load", "Load")  # Retain only base name, e.g., Load8
            elif "trans" in filename:
                element_code = parts[2]  # Retain full element name, e.g., trans1
                element = element_code.replace("trans", "Trans")
            else:
                print("Error in Conversion", parts)
                continue

            # Get the parameter from mapping
            parameter = parameter_mapping.get(parameter_code, "Unknown")

            # Construct the new filename
            new_filename = f"{Fault} {Location} {element} {parameter}.csv"
            old_filepath = os.path.join(directory_path, filename)
            new_filepath = os.path.join(directory_path, new_filename)

            # Rename the file if the new filename does not already exist
            if not os.path.exists(new_filepath):
                os.rename(old_filepath, new_filepath)
                # Move the file to the target folder
                moved_filepath = os.path.join(target_folder, new_filename)
                os.rename(new_filepath, moved_filepath)
                print(f'Renamed and moved: {filename} -> {moved_filepath}')
            else:
                print(f'Skipped: {new_filename} already exists.')

# Replace with the actual path to your folder
directory_path = r'C:\Users\FORSH\Desktop\OpenDSS\IEEE 9 Bus System'
rename_and_move_files(directory_path)
