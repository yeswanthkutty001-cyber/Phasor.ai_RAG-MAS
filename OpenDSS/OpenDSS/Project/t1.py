import tkinter as tk
from tkinter import messagebox
import matplotlib.pyplot as plt
from matplotlib.backends.backend_tkagg import FigureCanvasTkAgg
import random

# Sample data for the IEEE 9 Bus System
bus_data = {
    'Bus 1': {'Voltage': 1.04, 'Angle': 0},
    'Bus 2': {'Voltage': 1.025, 'Angle': -5.48},
    'Bus 3': {'Voltage': 1.025, 'Angle': -5.48},
}

line_data = {
    'Line 1-2': {'Status': 'Closed'},
    'Line 2-3': {'Status': 'Closed'},
}

# Function to display the electrical status of a bus
def show_bus_status(bus_name):
    status = f"{bus_name}: Voltage = {bus_data[bus_name]['Voltage']} p.u., Angle = {bus_data[bus_name]['Angle']}°"
    messagebox.showinfo("Bus Status", status)

# Function to toggle the status of a line
def toggle_line_status(line_name):
    current_status = line_data[line_name]['Status']
    new_status = 'Open' if current_status == 'Closed' else 'Closed'
    line_data[line_name]['Status'] = new_status
    messagebox.showinfo("Line Status", f"Line {line_name} is now {new_status}")

# Function to update the UI with real-time data (simulated here)
def update_data():
    for bus in bus_data:
        bus_data[bus]['Voltage'] += random.uniform(-0.01, 0.01)
        bus_data[bus]['Angle'] += random.uniform(-0.1, 0.1)
    canvas.draw_idle()
    root.after(1000, update_data)

# Creating the main window
root = tk.Tk()
root.title("Interactive IEEE 9 Bus System")

# Creating a Matplotlib figure
fig, ax = plt.subplots()
ax.set_xlim(0, 10)
ax.set_ylim(0, 10)

# Plotting buses and lines (simplified for this example)
ax.plot([2, 5], [7, 7], label='Line 1-2')
ax.plot([5, 8], [7, 3], label='Line 2-3')
ax.scatter([2, 5, 8], [7, 7, 3], label='Buses')

# Connecting events to the UI
canvas = FigureCanvasTkAgg(fig, master=root)
canvas.get_tk_widget().pack()

# Event bindings for hover and click actions
canvas.mpl_connect("button_press_event", lambda event: toggle_line_status('Line 1-2'))
canvas.mpl_connect("motion_notify_event", lambda event: show_bus_status('Bus 2'))

# Starting the data update loop
root.after(1000, update_data)

root.mainloop()
