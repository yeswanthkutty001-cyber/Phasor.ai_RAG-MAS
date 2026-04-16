# main
# Main Streamlit App integrating all functionalities

import websockets
import asyncio
import queue
import threading
import numpy as np
import cmath
import json
import random
import uuid
import pandas as pd
import joblib
import requests
from datetime import datetime
import os
import xgboost
import pickle
import streamlit as st
import plotly.graph_objs as go

from config import (
    API_SEND_URL, API_RECEIVE_URL_a, API_CLEAR_URL_a,
    FUNDAMENTAL_FREQUENCY, RATED_VOLTAGE, RATED_CURRENT,
    SAMPLES_PER_SECOND, TIME_STEP, NUM_HARMONICS, POWER_FACTOR,
    RESET_THRESHOLD, THRESHOLD_UNDER, THRESHOLD_YELLOW, THRESHOLD_RED,THRESHOLD_ORANGE,
    baseline_hum, baseline_prec, baseline_temp
)

from Sub_A_data_V1 import (
    calculate_instability_score, generate_voltage_waveform, generate_current_waveform,
    generate_voltage_reference, generate_current_reference, generate_frequency_variation,
    calculate_rocof, calculate_power, calculate_reactive_power, calculate_real_power,
    calculate_sequence_components, calculate_harmonics, perform_wavelet_transform,
    calculate_wavelet_energy, calculate_wavelet_entropy, generate_three_phase_signals,
    get_weather_params
)

import math
from utils.llm_report import run_llm_report_generation
from utils.harmonic_guide import show_harmonic_handbook
from utils.popup_messages import show_emergency_popup
from Components.load import run_load_shedding_app
from Components import resolver
from aiohttp import ClientSession


xgboost.set_config(verbosity=0)

# Global Flags
test_case_1 = False
test_case_2 = False
is_emergency_popup_shown = False
is_llm_report_generated = False
iteration_count = 0
stability_scores = []
stability_timestamps = []
plot_load_values= []
plot_time_steps  = []
model_input_buffer= []
model_calibration_buffer= []
model_calibration_counter= 0
llm_thread = None
result_queue = queue.Queue()

# Clear previous messages
try:
    requests.post(API_CLEAR_URL_a)
except Exception as e:
    st.error(f"Failed to clear previous messages: {e}")

# Async session
session = None

async def initialize_session():
    global session
    session = ClientSession()

async def close_session():
    global session
    if session:
        await session.close()

async def send_message_to_peer(message):
    global session
    try:
        async with session.post(API_SEND_URL, json=message) as response:
            return await response.json()
    except Exception as e:
        st.error(f"Error sending message to peer: {e}")
        return {}

async def receive_message_from_peer():
    global session
    try:
        async with session.get(API_RECEIVE_URL_a) as response:
            return await response.json()
    except Exception as e:
        st.error(f"Error receiving message from peer: {e}")
        return {}

async def handle_fault_detection(major_fault, trip_command, potential_fault,
                                 status_voltage, status_current, situation_status, substation_image_placeholder):
    global is_emergency_popup_shown
    fault_status = None

    if np.any(major_fault):
        status_voltage.error("Major fault detected: Sending tripping and warning commands.")
        status_current.error("Major fault detected: Sending tripping and warning commands.")
        await send_message_to_peer({
            'to_app': 'app_a',
            'message': "Critical fault detected in Substation A, initiating emergency trip commands."
        })
        fault_status = 3
    elif np.any(trip_command):
        status_voltage.warning("Trip commands issued to peer substations.")
        status_current.warning("Trip commands issued to peer substations.")
        await send_message_to_peer({
            'to_app': 'app_a',
            'message': "A Fault Detected in Substation A. Trip action recommended."
        })
        fault_status = 2
    elif np.any(potential_fault):
        status_voltage.warning("Potential fault detected.")
        status_current.warning("Potential fault detected.")
        await send_message_to_peer({
            'to_app': 'app_a',
            'message': "Minor Fault Detected in Substation A. Please assess."
        })
        fault_status = 1
    else:
        status_voltage.success("No faults detected.")
        status_current.success("No faults detected.")
        await send_message_to_peer({
            'to_app': 'app_a',
            'message': "Substation B is operating normally."
        })
        fault_status = 0

    response = await receive_message_from_peer()
    messages = response.get('messages', [])
    if messages:
        latest_msg = messages[-1]
        if latest_msg == "Substation A is operating normally." and fault_status == 0:
            situation_status.success(latest_msg)
            substation_image_placeholder.image("assets\SUB-A.gif")
        elif latest_msg == "Substation A is operating normally.":
            situation_status.warning("**WARNING**")
            substation_image_placeholder.image("assets\SUB-A-F.gif")
        elif latest_msg == "Critical fault detected in Substation A, initiating emergency trip commands.":
            situation_status.error(latest_msg)
            substation_image_placeholder.image("assets\SUB-A-F.gif")
            if not is_emergency_popup_shown:
                show_emergency_popup()
                is_emergency_popup_shown = True
        else:
            situation_status.warning(latest_msg)
            substation_image_placeholder.image("assets\SUB-A-F.gif")
            if not is_emergency_popup_shown:
                show_emergency_popup()
                is_emergency_popup_shown = True
    else:
        substation_image_placeholder.image("assets\SUB-A.gif")
        situation_status.error("Error in connection")


st.set_page_config(page_title="Substation A RAG-MAS", layout="wide", page_icon="🖥️")

st.title("⚡️Resilient & Adaptive Grid Control using Multi-Agent Systems⚡️")
st.subheader(" ",divider='orange')

tab_overview, tab_sequence, tab_phase, tab_stability, tab_forecasting, tab_outage, tab_resolver = st.tabs(["🏠 Overview", "🔍 Sequence Components", "📈 Phase Analysis", "⚖️ Stability","🔮 Load Forecast","⚡️Outage Recommendations", '🛠 Fault Resolver'])

with tab_overview:
    container_main = st.container(border=True)
    col_left, col_mid, col_right = container_main.columns([1,3,1])
    with col_left:
        st.subheader("Sys Params 🖥️",divider="orange")
        with st.container(border=True):
         frequency_display = st.empty()
        with st.container(border=True):
         rocof_display = st.empty()
        with st.container(border=True):
         power_factor_display = st.empty()
        with st.container(border=True):
         total_power_display = st.empty()
        with st.container(border=True):
         reactive_power_display = st.empty()
        with st.container(border=True):
         real_power_display = st.empty()
    
    with col_mid:
        st.subheader("Substation Layout 🔎",divider="orange")
        layout_container = st.container(border=True)
        layout_left, layout_right = layout_container.columns([1,0.7])
        with layout_left:
            st.warning("The Single-line diagram offers a system overview.")
        with layout_right:
            st.write(" ")
            timestamp_display = st.empty()
        with st.container(border=True):
            col_stat1, col_stat2, col_stat3 = st.columns([1,1,2])
            with col_stat1:
                st.markdown("***Voltage Status:***")
                voltage_status_display = st.empty()
            with col_stat2:
                st.markdown("***Current Status:***")
                current_status_display = st.empty()
            with col_stat3:
                st.markdown("***Situation:***")
                situation_status_display = st.empty()

        substation_image_display = st.empty()

    with col_right:
        st.subheader("V & I Readings ⚡",divider="orange")
        with st.container(border=True):
         voltage_va_display = st.empty()
        with st.container(border=True):
         voltage_vb_display = st.empty()
        with st.container(border=True): 
         voltage_vc_display = st.empty()

        with st.container(border=True):
         current_ia_display = st.empty()
        with st.container(border=True): 
         current_ib_display = st.empty()
        with st.container(border=True):
         current_ic_display = st.empty()
        
        
    st.subheader(" ",divider='orange')

with tab_sequence:
    with st.container(border=True):
     st.subheader("Dynamic Sequence Component Analysis 🎯",divider="orange")
     seq_container = st.container(border=True)
     col_seq_left, col_seq_right = seq_container.columns([0.7,0.9])
     with col_seq_left:
        with st.container(border=True):
         st.markdown("### Sequence Component Analysis:")
        # seq_m_container=st.container(border=True)
         se1,se2,se3 = st.columns(3)
         with se1:
          with st.container(border=True):
           seq_pos_display = st.empty()
         with se2:
          with st.container(border=True):
           seq_neg_display = st.empty()
         with se3:
          with st.container(border=True):
           seq_zero_display = st.empty()
        # st.divider()
        with st.container(border=True):
            st.subheader("Diagnostic Tool 🛠")
            st.warning("Model output is a rough estimate. Use caution.")
            st.markdown("***Model Output:***")
            fault_classification_display = st.empty()

     with col_seq_right:
        with st.container(border=True):
            # st.write(" ")
            seq_fig = go.Figure()
            seq_fig.add_trace(go.Bar(y=[], name='Positive Seq.'))
            seq_fig.add_trace(go.Bar(y=[], name='Negative Seq.'))
            seq_fig.add_trace(go.Bar(y=[], name='Zero Seq.'))
            seq_fig.update_layout(title='Sequence Component Analysis')
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            sequence_chart = st.plotly_chart(seq_fig, use_container_width=True,key=unique_key)

with tab_phase:
    # Phase analysis and harmonic displays handled here
    with st.container(border=True):
        st.subheader("Phase A Dynamic Harmonic Analysis 📊",divider="orange")
        with st.container(border=True):
            st.markdown("***Top 5 Harmonic Magnitudes:***")
            phase_1 = st.container(border=True)
            col_a1, col_a2, col_a3, col_a4, col_a5 = phase_1.columns(5)
            with col_a1:
             with st.container(border=True):
              harmonic_a_1 = st.empty()
            with col_a2:
             with st.container(border=True):
              harmonic_a_2 = st.empty()
            with col_a3:
             with st.container(border=True):
              harmonic_a_3 = st.empty()
            with col_a4:
             with st.container(border=True):
              harmonic_a_4 = st.empty()
            with col_a5:
             with st.container(border=True):
              harmonic_a_5 = st.empty()

        left_col_a, right_col_a = st.columns([1,0.8])
        with left_col_a:
            with st.container(border=True):
                harmonic_fig_a = go.Figure()
                for i in range(10):
                    harmonic_fig_a.add_trace(go.Bar(name=f'Harmonic {i+1}', y=[]))
                harmonic_fig_a.update_layout(title='Harmonics (Phase A)',xaxis_title='Harmonic Order', yaxis_title='Magnitude')
                unique_key = f'sequence_chart_{uuid.uuid4()}'
                harmonic_chart_a = st.plotly_chart(harmonic_fig_a, use_container_width=True,key=unique_key)
            p1,p2 = st.columns([1,0.2])
            with p1:
             st.write(" ")
             st.write(" ")
             st.warning("Consult the Harmonic Handbook for more details.")
            with p2:
             st.write(" ")
             if st.button("Handbook for Harmonics"):
                show_harmonic_handbook()

        with right_col_a:
            with st.container(border=True):
             wavelet_a_plot = st.empty()
            sd1,sd2,sd3 = st.columns([0.5,0.4,0.4])
            with sd1:
             with st.container(border=True):
              entropy_a_display = st.empty()
            with sd2:
               st.write(" ")
            with sd3:
               st.write(" ")

    with st.container(border=True):
        st.subheader("Phase B Dynamic Harmonic Analysis 📊", divider="orange")
        with st.container(border=True):
            st.markdown("***Top 5 Harmonic Magnitudes:***")
            phase_b_container = st.container(border=True)
            col_b1, col_b2, col_b3, col_b4, col_b5 = phase_b_container.columns(5)
            
            with col_b1:
                with st.container(border=True):
                    harmonic_b_1 = st.empty()
            with col_b2:
                with st.container(border=True):
                    harmonic_b_2 = st.empty()
            with col_b3:
                with st.container(border=True):
                    harmonic_b_3 = st.empty()
            with col_b4:
                with st.container(border=True):
                    harmonic_b_4 = st.empty()
            with col_b5:
                with st.container(border=True):
                    harmonic_b_5 = st.empty()

        left_col_b, right_col_b = st.columns([1, 0.8])
        
        with left_col_b:
            with st.container(border=True):
                harmonic_fig_b = go.Figure()
                for i in range(10):
                    harmonic_fig_b.add_trace(go.Bar(name=f'Harmonic {i+1}', y=[]))
                harmonic_fig_b.update_layout(title='Harmonics (Phase B)', xaxis_title='Harmonic Order', yaxis_title='Magnitude')
                unique_key = f'sequence_chart_{uuid.uuid4()}'
                harmonic_chart_b = st.plotly_chart(harmonic_fig_b, use_container_width=True,key=unique_key)
        
        with right_col_b:
            with st.container(border=True):
                wavelet_b_plot = st.empty()
            sd11,sd12,sd13 = st.columns([0.5,0.4,0.4])
            with sd11:
             with st.container(border=True):
              entropy_b_display = st.empty()
            with sd12:
               st.write(" ")
            with sd13:
               st.write(" ")

    # Phase C
    with st.container(border=True):
        st.subheader("Phase C Dynamic Harmonic Analysis 📊", divider="orange")
        with st.container(border=True):
            st.markdown("***Top 5 Harmonic Magnitudes:***")
            phase_c_container = st.container(border=True)
            col_c1, col_c2, col_c3, col_c4, col_c5 = phase_c_container.columns(5)
            
            with col_c1:
                with st.container(border=True):
                    harmonic_c_1 = st.empty()
            with col_c2:
                with st.container(border=True):
                    harmonic_c_2 = st.empty()
            with col_c3:
                with st.container(border=True):
                    harmonic_c_3 = st.empty()
            with col_c4:
                with st.container(border=True):
                    harmonic_c_4 = st.empty()
            with col_c5:
                with st.container(border=True):
                    harmonic_c_5 = st.empty()

        left_col_c, right_col_c = st.columns([1, 0.8])
        
        with left_col_c:
            with st.container(border=True):
                harmonic_fig_c = go.Figure()
                for i in range(10):
                    harmonic_fig_c.add_trace(go.Bar(name=f'Harmonic {i+1}', y=[]))
                harmonic_fig_c.update_layout(title='Harmonics (Phase C)', xaxis_title='Harmonic Order', yaxis_title='Magnitude')
                unique_key = f'sequence_chart_{uuid.uuid4()}'
                harmonic_chart_c = st.plotly_chart(harmonic_fig_c, use_container_width=True,key=unique_key)
        
        with right_col_c:
            with st.container(border=True):
                wavelet_c_plot = st.empty()
            sd111,sd112,sd113 = st.columns([0.5,0.4,0.4])
            with sd111:
             with st.container(border=True):
              entropy_c_display = st.empty()
            with sd112:
               st.write(" ")
            with sd113:
               st.write(" ")

with tab_stability:
    with st.container(border=True):
        st.subheader("Stability Score Calculator ⚖️",divider="orange")
        left_stab_col, right_stab_col = st.columns([1.5,2])
        with left_stab_col:
            st.markdown("***Metrics to Calculate Stability Score:***")
            cs = st.container(border=True)
            sed1,sed2 = cs.columns(2)
            with sed1:
             with st.container(border=True):
              system_voltage_metric = st.empty()
             with st.container(border=True):
              system_current_metric = st.empty()
            with sed2:
             with st.container(border=True):
              system_frequency_metric = st.empty()
             with st.container(border=True):
              system_pf_metric = st.empty()
            sys = st.container(border=True)
            qw1,qw2 = st.columns(2)
            with qw1:
             st.markdown("***System Health:🔰***")
             system_health_display = st.empty()
            with qw2:
             with st.container(border=True):
              stability_score_display = st.empty()
        with right_stab_col:
            st.write(" ")
            st.write(" ")
            stability_plot_display = st.empty()

with tab_forecasting:
    with st.container(border=True):
        st.subheader("Load Forecasting 📈 *[:blue[Conceptual Feature]]*",divider="orange")
        ld1,ld2=st.columns([1.5,2])
        with ld1:
                st.write(" ")
                with st.container(border=True):
                    st.markdown("***Environmental Parameters:***")
                    en1,en2,en3 = st.columns(3)
                    with en1: 
                     with st.container(border=True):
                        temperature_display = st.empty()
                    with en2:
                     with st.container(border=True):
                        humidity_display = st.empty()
                    with en3:
                     with st.container(border=True):
                        wind_speed_display = st.empty()

                with st.container(border=True):
                    st.markdown("***Load Consumption:***")
                    ldc1,ldc2,ldc3 = st.columns([1,1,1])
                    with ldc1:
                     with st.container(border=True):
                        current_load_display = st.empty()
                    with ldc2:
                     with st.container(border=True):
                        load_forecast_display = st.empty()
                    with ldc3:
                     load_message_placeholder = st.empty()

                # st.markdown("***Load Consumption Condition:***")
                # load_message_placeholder = st.empty()
        with ld2:
                st.write(" ")
                load_forecast_plot = st.empty()
        cal_message = st.empty()


def build_load_figure(xvals, yvals, pred_val):
    fig= go.Figure()

    # The actual load line
    fig.add_trace(go.Scatter(
        x=xvals, y=yvals,
        mode='lines+markers',
        name='Actual Load',
        line=dict(color='blue')
    ))
    # Predicted next from the last actual
    if len(xvals)>0:
        last_x= xvals[-1]
        last_y= yvals[-1]
        fig.add_trace(go.Scatter(
            x=[last_x, last_x+1],
            y=[last_y, pred_val],
            mode='lines+markers',
            name='Predicted Next',
            line=dict(color='red', dash='dot')
        ))

    # Color-coded background shapes
    shapes= [
        dict(type="rect", xref="paper", yref="y",
             x0=0, x1=1, y0=0, y1=THRESHOLD_UNDER,
             fillcolor="blue", opacity=0.1, layer="below", line_width=0),
        dict(type="rect", xref="paper", yref="y",
             x0=0, x1=1,
             y0=THRESHOLD_UNDER, y1=THRESHOLD_YELLOW,
             fillcolor="lightgreen", opacity=0.1, layer="below", line_width=0),
        dict(type="rect", xref="paper", yref="y",
             x0=0, x1=1,
             y0=THRESHOLD_YELLOW, y1=THRESHOLD_ORANGE,
             fillcolor="yellow", opacity=0.1, layer="below", line_width=0),
        dict(type="rect", xref="paper", yref="y",
             x0=0, x1=1,
             y0=THRESHOLD_ORANGE, y1=THRESHOLD_RED,
             fillcolor="orange", opacity=0.1, layer="below", line_width=0),
        dict(type="rect", xref="paper", yref="y",
             x0=0, x1=1,
             y0=THRESHOLD_RED, y1=300,
             fillcolor="red", opacity=0.1, layer="below", line_width=0),

        # Horizontal lines
        dict(type="line", xref="paper", yref="y",
             x0=0, x1=1,
             y0=THRESHOLD_UNDER, y1=THRESHOLD_UNDER,
             line=dict(color="blue", width=2,dash='dot')),
        dict(type="line", xref="paper", yref="y",
             x0=0, x1=1,
             y0=THRESHOLD_YELLOW, y1=THRESHOLD_YELLOW,
             line=dict(color="green", width=2,dash='dot')),
        dict(type="line", xref="paper", yref="y",
             x0=0, x1=1,
             y0=THRESHOLD_ORANGE, y1=THRESHOLD_ORANGE,
             line=dict(color="orange", width=2,dash='dot')),
        dict(type="line", xref="paper", yref="y",
             x0=0, x1=1,
             y0=THRESHOLD_RED, y1=THRESHOLD_RED,
             line=dict(color="red", width=3,dash='dot'))
    ]

    fig.update_layout(
        title="Load Forecast (Last 30 points)",
        xaxis_title="Time Steps",
        yaxis_title="Load",
        shapes=shapes,
        yaxis=dict(range=[160,380]),
        legend=dict(x=0, y=1.1, orientation="h")
    )
    return fig

def build_feature_row(h, dow, m, temp, hum, prec, last24):
    """Construct one row of model features with 24-lag columns."""
    row= {
        "Hour": h,
        "DayOfWeek": dow,
        "Month": m,
        "Temperature": temp,
        "Humidity": hum,
        "Precipitation": prec
    }
    for i in range(1,25):
        row[f"lag_{i}"] = last24[-i]
    return pd.DataFrame([row])


with tab_outage:
    run_load_shedding_app()

with tab_resolver:
    with st.container(border=True):
        resolver.run_resolver()
        

async def stream_data():
    global iteration_count, is_llm_report_generated, llm_thread, test_case_1, test_case_2,model_calibration_counter,baseline_temp,baseline_hum,baseline_prec,plot_time_steps,plot_load_values,model_input_buffer,model_calibration_buffer
    await initialize_session()
    try:
        while True:
            try:
             va, vb, vc, ia, ib, ic, va_ref, vb_ref, vc_ref, ia_ref, ib_ref, ic_ref, freqs, rocof, stability_val, we_a, ent_a, we_b, ent_b, we_c, ent_c, harmonic_a, harmonic_b, harmonic_c , real_load = generate_three_phase_signals(test_case_2)
            except Exception as e:
                st.error("Simulation is not running. Ensure the simulation is running to display the data.",icon="⚠")
                st.warning("Rerun the script after running the simulation to display values.",icon="🛠")
                break 

            va_rms = np.sqrt(np.mean(va**2))
            vb_rms = np.sqrt(np.mean(vb**2))
            vc_rms = np.sqrt(np.mean(vc**2))
            ia_rms = np.sqrt(np.mean(ia**2))
            ib_rms = np.sqrt(np.mean(ib**2))
            ic_rms = np.sqrt(np.mean(ic**2))

            va_diff = np.abs(va - va_ref)
            vb_diff = np.abs(vb - vb_ref)
            vc_diff = np.abs(vc - vc_ref)
            ia_diff = np.abs(ia - ia_ref)
            ib_diff = np.abs(ib - ib_ref)
            ic_diff = np.abs(ic - ic_ref)

            max_stalk_v = np.maximum(np.maximum(va_diff, vb_diff), vc_diff)
            max_stalk_i = np.maximum(np.maximum(ia_diff, ib_diff), ic_diff)

            thresholds_v = 30
            thresholds_c = 8

            major_fault = (max_stalk_v > thresholds_v*2) | (max_stalk_i > thresholds_c*2)
            trip_command = (max_stalk_v > thresholds_v*1.5) | (max_stalk_i > thresholds_c*1.5)
            potential_fault = (max_stalk_v > thresholds_v) | (max_stalk_i > thresholds_c)

            await handle_fault_detection(
                major_fault, trip_command, potential_fault,
                voltage_status_display, current_status_display,
                situation_status_display, substation_image_display
            )

            avg_freq = np.mean(freqs)
            avg_rocof = np.mean(rocof)
            ac_power = calculate_power(va_rms, ia_rms, vb_rms, ib_rms, vc_rms, ic_rms)
            q_power = calculate_reactive_power(va_rms, ia_rms, vb_rms, ib_rms, vc_rms, ic_rms)
            real_p = calculate_real_power(va_rms, ia_rms, vb_rms, ib_rms, vc_rms, ic_rms)
            avg_active_p = ac_power  # Assuming calculate_power returns scalar
            avg_reactive_p = q_power
            real_p = real_p

            current_timestamp = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
            timestamp_display.markdown(f"**Last updated:** {current_timestamp}")

            v_for_stability = (va_rms + vb_rms + vc_rms) / 3
            c_for_stability = (ia_rms + ib_rms + ic_rms) / 3
            f_for_stability = avg_freq
            pf_for_stability = np.random.uniform(0.8, 0.9)  # Placeholder for actual PF

            stability_val = calculate_instability_score(c_for_stability, v_for_stability, f_for_stability, pf_for_stability)
            system_voltage_metric.metric("System Voltage", f"{v_for_stability:.4f} Kv", "Weightage 0.2")
            system_current_metric.metric("System Current", f"{c_for_stability:.4f} KA", "Weightage 0.3")
            system_frequency_metric.metric("System Frequency", f"{f_for_stability:.4f} Hz", "Weightage 0.3")
            system_pf_metric.metric("System PF", f"{pf_for_stability:.4f}", "Weightage 0.2")
            stability_score_display.metric("Stability Score", f"{stability_val:.4f}")

            if 0.95 < stability_val < 1.05:
                system_health_display.success("System is Stable and Functional")
            else:
                system_health_display.warning("System Instability Detected")

            stability_scores.append(stability_val)
            stability_timestamps.append(datetime.now())
            if len(stability_scores) > 60:
                stability_scores[:] = stability_scores[-60:]
                stability_timestamps[:] = stability_timestamps[-60:]

            main_trace = go.Scatter(
                x=stability_timestamps, 
                y=stability_scores, 
                mode='lines+markers',
                name='Stability Score',
                line=dict(color='blue')
            )
            line_low = go.Scatter(
                x=[min(stability_timestamps), max(stability_timestamps)],
                y=[0.95, 0.95],
                mode='lines',
                line=dict(color='red', dash='dash'),
                name="Lower Threshold"
            )
            line_high = go.Scatter(
                x=[min(stability_timestamps), max(stability_timestamps)],
                y=[1.05, 1.05],
                mode='lines',
                line=dict(color='red', dash='dash'),
                name="Upper Threshold"
            )

            stab_fig = go.Figure(data=[main_trace, line_low, line_high])
            stab_fig.update_layout(title='Stability Monitor', xaxis_title='Time', yaxis_title='Score', showlegend=True)
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            stability_plot_display.plotly_chart(stab_fig, use_container_width=True, key=unique_key)

            frequency_display.metric("Frequency (Hz)", f"{avg_freq:.2f} Hz")
            rocof_display.metric("ROCOF (Hz/s)", f"{avg_rocof:.2f} Hz/s")
            total_power_display.metric("Total Apparent Power (Kva)", f"{avg_active_p:.1f} Kva")
            reactive_power_display.metric("Total Reactive Power (Kvar)", f"{avg_reactive_p:.1f} Kvar")
            real_power_display.metric("Total Real Power (Kw)", f"{real_p:.1f} Kw")

            voltage_va_display.metric("RMS Va (Kv)", f"{va_rms:.2f} Kv")
            voltage_vb_display.metric("RMS Vb (Kv)", f"{vb_rms:.2f} Kv")
            voltage_vc_display.metric("RMS Vc (Kv)", f"{vc_rms:.2f} Kv")

            current_ia_display.metric("RMS Ia (KA)", f"{ia_rms:.2f} KA")
            current_ib_display.metric("RMS Ib (KA)", f"{ib_rms:.2f} KA")
            current_ic_display.metric("RMS Ic (KA)", f"{ic_rms:.2f} KA")

            pf_random = np.random.uniform(0.7, 0.9)
            power_factor_display.metric("Power Factor (PF)", f"{pf_random:.2f}")

            Ia_rect = cmath.rect(ia_rms, 0)
            Ib_rect = cmath.rect(ib_rms, -2 * math.pi / 3)
            Ic_rect = cmath.rect(ic_rms, 2 * math.pi / 3)
            I1, I2, I0 = calculate_sequence_components(Ia_rect, Ib_rect, Ic_rect)
            max_seq = max(I1, I2, I0)
            if max_seq > 0:
                I1 /= max_seq
                I2 /= max_seq
                I0 /= max_seq

            seq_pos_display.metric("Positive Seq (A)", f"{I1:.4f}")
            seq_neg_display.metric("Negative Seq (A)", f"{I2:.4f}")
            seq_zero_display.metric("Zero Seq (A)", f"{I0:.4f}")

            try:
                model = joblib.load('model/fault_classifier_model.pkl')
                prediction = model.predict(np.array([[I1, I2, I0]]))
                fault_map = {
                    0: "Nominal",
                    1: "SLG",
                    2: "LL",
                    3: "LLG",
                    4: "LLL",
                    5: "LLLG",
                    6: "Open_Conductor"
                }
                fault_type = fault_map.get(prediction[0], "Unknown")
                if fault_type == "Nominal":
                    fault_classification_display.success("System operating normally.")
                else:
                    fault_classification_display.error(f"Potential {fault_type} fault detected")
            except Exception as e:
                fault_classification_display.error(f"Error loading or predicting with the model: {e}")

            # Update Sequence Chart
            seq_fig.data[0].y = [I1]
            seq_fig.data[1].y = [I2]
            seq_fig.data[2].y = [I0]
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            sequence_chart.plotly_chart(seq_fig, use_container_width=True, key=unique_key)

            # Harmonics for A
            harmonic_a = calculate_harmonics(va)
            top_a_indices = np.argsort(harmonic_a)[-10:][::-1]  # Top 5
            top_a_mags = harmonic_a[top_a_indices]
            harmonic_a_1.metric(f"Harmonic {top_a_indices[0]+1} (Fundamental Freq.)", f"{top_a_mags[0]:.4f}")
            harmonic_a_2.metric(f"Harmonic {top_a_indices[1]+1}", f"{top_a_mags[1]:.4f}")
            harmonic_a_3.metric(f"Harmonic {top_a_indices[2]+1}", f"{top_a_mags[2]:.4f}")
            harmonic_a_4.metric(f"Harmonic {top_a_indices[3]+1}", f"{top_a_mags[3]:.4f}")
            harmonic_a_5.metric(f"Harmonic {top_a_indices[4]+1}", f"{top_a_mags[4]:.4f}")

            for i, idx in enumerate(top_a_indices):
                harmonic_fig_a.data[i].x = [f"{idx+1}th"]
                harmonic_fig_a.data[i].y = [top_a_mags[i]]
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            harmonic_chart_a.plotly_chart(harmonic_fig_a, use_container_width=True, key=unique_key)

            # Harmonics for B
            harmonic_b = calculate_harmonics(vb)
            top_b_indices = np.argsort(harmonic_b)[-10:][::-1]  # Top 5
            top_b_mags = harmonic_b[top_b_indices]
            harmonic_b_1.metric(f"Harmonic {top_b_indices[0]+1} (Fundamental Freq.)", f"{top_b_mags[0]:.4f}")
            harmonic_b_2.metric(f"Harmonic {top_b_indices[1]+1}", f"{top_b_mags[1]:.4f}")
            harmonic_b_3.metric(f"Harmonic {top_b_indices[2]+1}", f"{top_b_mags[2]:.4f}")
            harmonic_b_4.metric(f"Harmonic {top_b_indices[3]+1}", f"{top_b_mags[3]:.4f}")
            harmonic_b_5.metric(f"Harmonic {top_b_indices[4]+1}", f"{top_b_mags[4]:.4f}")
            for i, idx in enumerate(top_b_indices):
                harmonic_fig_b.data[i].x = [f"{idx+1}th"]
                harmonic_fig_b.data[i].y = [top_b_mags[i]]
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            harmonic_chart_b.plotly_chart(harmonic_fig_b, use_container_width=True,key=unique_key)

            # Harmonics for C
            harmonic_c = calculate_harmonics(vc)
            top_c_indices = np.argsort(harmonic_c)[-10:][::-1]  # Top 5
            top_c_mags = harmonic_c[top_c_indices]
            harmonic_c_1.metric(f"Harmonic {top_c_indices[0]+1} (Fundamental Freq.)", f"{top_c_mags[0]:.4f}")
            harmonic_c_2.metric(f"Harmonic {top_c_indices[1]+1}", f"{top_c_mags[1]:.4f}")
            harmonic_c_3.metric(f"Harmonic {top_c_indices[2]+1}", f"{top_c_mags[2]:.4f}")
            harmonic_c_4.metric(f"Harmonic {top_c_indices[3]+1}", f"{top_c_mags[3]:.4f}")
            harmonic_c_5.metric(f"Harmonic {top_c_indices[4]+1}", f"{top_c_mags[4]:.4f}")
            for i, idx in enumerate(top_c_indices):
                harmonic_fig_c.data[i].x = [f"{idx+1}th"]
                harmonic_fig_c.data[i].y = [top_c_mags[i]]
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            harmonic_chart_c.plotly_chart(harmonic_fig_c, use_container_width=True,key=unique_key)

            # Wavelet Analysis
            coeffs_a, freqs_a = perform_wavelet_transform(va)
            we_a = calculate_wavelet_energy(coeffs_a)
            ent_a = calculate_wavelet_entropy(coeffs_a)

            coeffs_b, freqs_b = perform_wavelet_transform(vb)
            we_b = calculate_wavelet_energy(coeffs_b)
            ent_b = calculate_wavelet_entropy(coeffs_b)

            coeffs_c, freqs_c = perform_wavelet_transform(vc)
            we_c = calculate_wavelet_energy(coeffs_c)
            ent_c = calculate_wavelet_entropy(coeffs_c)

            fig_a_wave = go.Figure(data=go.Bar(x=freqs_a, y=we_a))
            fig_a_wave.update_layout(title='Wavelet Energy (Phase A)', xaxis_type="linear", yaxis_type="log")
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            wavelet_a_plot.plotly_chart(fig_a_wave, use_container_width=True,key=unique_key)
            entropy_a_display.metric("Wavelet Entropy (A)", f"{ent_a:.4f}")

            fig_b_wave = go.Figure(data=go.Bar(x=freqs_b, y=we_b))
            fig_b_wave.update_layout(title='Wavelet Energy (Phase B)', xaxis_type="linear", yaxis_type="log")
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            wavelet_b_plot.plotly_chart(fig_b_wave, use_container_width=True,key=unique_key)
            entropy_b_display.metric("Wavelet Entropy (B)", f"{ent_b:.4f}")

            fig_c_wave = go.Figure(data=go.Bar(x=freqs_c, y=we_c))
            fig_c_wave.update_layout(title='Wavelet Energy (Phase C)', xaxis_type="linear", yaxis_type="log")
            unique_key = f'sequence_chart_{uuid.uuid4()}'
            wavelet_c_plot.plotly_chart(fig_c_wave, use_container_width=True,key=unique_key)
            entropy_c_display.metric("Wavelet Entropy (C)", f"{ent_c:.4f}")

            if model_calibration_counter <= 24:
                model_calibration_counter += 1
                plot_time_steps.append(model_calibration_counter)
                plot_load_values.append(real_load)
                model_calibration_buffer.append(real_load)
                cal_message.warning(f"Model calibration in progress: {model_calibration_counter} out of 24 steps completed",icon="🛠")

            if len(model_calibration_buffer)==24:
                load_model = joblib.load('model/load_forecasting.pkl')
                cal_message.success(f"Model Calibration Success",icon="💡")
                now_local= datetime.now()
                hour= now_local.hour
                dow = now_local.weekday()
                mon = now_local.month

                if model_calibration_counter == 24:
                    model_input_buffer= model_calibration_buffer
                    model_calibration_counter += 1

                baseline_temp+= random.uniform(-0.3,0.3)
                baseline_temp= max(10, min(45, baseline_temp))
                baseline_hum += random.uniform(-0.5,0.5)
                baseline_hum= max(0, min(100, baseline_hum))
                baseline_prec+= random.uniform(-0.01,0.01)
                baseline_prec= max(0, min(30, baseline_prec))

                temperature_display.metric("Temperature (°C)", f"{baseline_temp:.2f} °C")
                humidity_display.metric("Humidity (%)", f"{baseline_hum:.2f} %")
                wind_speed_display.metric("Wind Speed (m/s)", f"{baseline_prec:.2f} m/s")

                df_in= build_feature_row(hour,dow,mon, baseline_temp, baseline_hum, baseline_prec, model_input_buffer)
                y_pred= load_model.predict(df_in)[0]
                load_fig= build_load_figure(plot_time_steps, plot_load_values, y_pred)
                unique_load= f'load_chart_{uuid.uuid4()}'
                load_forecast_plot.plotly_chart(load_fig, use_container_width=True, key=unique_load)

                if y_pred< THRESHOLD_UNDER:
                    load_message_placeholder.markdown('<p style="color: blue; font-size: 16px;"><strong><span style="font-size: 36px;">Under</span><br><span style="font-size: 25px;">usage predicted</span></strong></p>', unsafe_allow_html=True)
                elif y_pred> THRESHOLD_RED:
                    load_message_placeholder.markdown('<p style="color: red; font-size: 16px;"><strong><span style="font-size: 36px;">Extreme Over</span><br><span style="font-size: 25px;">usage predicted</span></strong></p>', unsafe_allow_html=True)
                elif y_pred> THRESHOLD_ORANGE:
                    # load_message_placeholder.error("**Over**  \nUsage predicted")
                    load_message_placeholder.markdown('<p style="color: orange; font-size: 16px;"><strong><span style="font-size: 36px;">Over</span><br><span style="font-size: 25px;">usage predicted</span></strong></p>', unsafe_allow_html=True)
                elif y_pred> THRESHOLD_YELLOW:
                    load_message_placeholder.st.markdown('<p style="color: yellow; font-size: 16px;"><strong><span style="font-size: 36px;">Moderate</span><br><span style="font-size: 25px;">usage predicted</span></strong></p>', unsafe_allow_html=True)
                else:
                    load_message_placeholder.markdown('<p style="color: light green; font-size: 16px;"><strong><span style="font-size: 36px;">Normal</span><br><span style="font-size: 25px;">usage predicted</span></strong></p>', unsafe_allow_html=True)

                # actual_next= y_pred + random.uniform(-2,2)

                real_load = real_load + random.uniform(-2,2)
                # Update model input buffer (24-lag)
                # model_input_buffer.append(actual_next)
                model_input_buffer.append(real_load)
                if len(model_input_buffer)>24:
                    model_input_buffer.pop(0)

                # Update chart data, only keep 30
                # plot_load_values.append(actual_next)
                plot_load_values.append(real_load)
                plot_time_steps.append(plot_time_steps[-1]+1)
                if len(plot_load_values)>10:
                    plot_load_values= plot_load_values[-10:]
                    plot_time_steps= plot_time_steps[-10:]

                current_load_display.metric("Current Load (Kw)", f"{real_load:.2f} Kw")
                load_forecast_display.metric("Load Forecast (Kw)", f"{y_pred:.2f} Kw")

            # Trigger LLM Report if stability too high
            if not (0.93 < stability_val < 1.1) and not is_llm_report_generated:
                is_llm_report_generated = True
                data_for_report = {
                    'va_rms': va_rms,
                    'vb_rms': vb_rms,
                    'vc_rms': vc_rms,
                    'ia_rms': ia_rms,
                    'ib_rms': ib_rms,
                    'ic_rms': ic_rms,
                    'avg_frequency': avg_freq,
                    'avg_rocof': avg_rocof,
                    'avg_active_power': avg_active_p,
                    'avg_reactive_power': avg_reactive_p,
                    'real_power': real_p,
                    'Power_Factor_da': pf_random,
                    'I1': I1,
                    'I2': I2,
                    'I0': I0,
                    'top_harmonics_a': top_a_mags.tolist(),
                    'top_harmonics_b': top_b_mags.tolist(),
                    'top_harmonics_c': top_c_mags.tolist(),
                    'wavelet_entropy_a': ent_a,
                    'wavelet_entropy_b': ent_b,
                    'wavelet_entropy_c': ent_c,
                    'Stability_da': stability_val
                }

                if llm_thread is None or not llm_thread.is_alive():
                    llm_thread = threading.Thread(
                        target=run_llm_report_generation, 
                        args=(data_for_report, result_queue)
                    )
                    llm_thread.start()
                    st.toast("Generating AI report...", icon="🤖")

            if not result_queue.empty() and is_llm_report_generated and iteration_count == 7 and any("report" in f and f.endswith(".html") for f in os.listdir("Reports History")):
                st.toast("Report Saved Successfully", icon="✅")
                llm_thread.join()

            iteration_count += 1
            if iteration_count >= RESET_THRESHOLD:
                is_llm_report_generated = False
                iteration_count = 0

            await asyncio.sleep(0.5)
    except Exception as e:
        st.error(f"Error in stream_data: {e}")
    finally:
        await close_session()
        if llm_thread and llm_thread.is_alive():
            llm_thread.join()

if __name__ == "__main__":
    try:
        asyncio.run(stream_data())
    except Exception as e:
        st.error(f"Failed to run the Streamlit app: {e}")

