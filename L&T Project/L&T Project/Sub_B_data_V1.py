# data_generation
# Handles data retrieval from Cassandra, signal processing, stability calculations, etc.

import numpy as np
import cmath
import math
import pywt
import random
import logging
import warnings
from datetime import datetime
from cassandra.cluster import Cluster
from cassandra.query import SimpleStatement

from config import (
    FUNDAMENTAL_FREQUENCY,
    RATED_VOLTAGE,
    RATED_CURRENT,
    SAMPLES_PER_SECOND,
    TIME_STEP,
    NUM_HARMONICS,
    POWER_FACTOR,
    W_CURRENT,
    W_VOLTAGE,
    W_FREQUENCY,
    W_POWER_FACTOR,
    ACCEPTABLE_CURRENT,
    ACCEPTABLE_VOLTAGE,
    ACCEPTABLE_FREQUENCY,
    ACCEPTABLE_PF,
    CASSANDRA_CONTACT_POINTS,
    CASSANDRA_PORT,
    CASSANDRA_KEYSPACE, 
    RANDOM_ADJUSTMENT_RANGE
)

#########################
# Logging Configuration
#########################
# logging.basicConfig(level=logging.INFO)
# logging.basicConfig(level=logging.WARNING)
logger = logging.getLogger(__name__)

# Suppress warnings from the Cassandra driver
logging.getLogger("cassandra").setLevel(logging.ERROR)

warnings.filterwarnings("ignore")

#########################
# Cassandra Connection
#########################
class CassandraConnector:
    def __init__(self, contact_points, port, keyspace):
        try:
            self.cluster = Cluster(contact_points=contact_points, port=port)
            self.session = self.cluster.connect(keyspace)
            # logger.info("Connected to Cassandra successfully.")
        except Exception as e:
            logger.error(f"Failed to connect to Cassandra: {e}")
            raise e

    def get_latest_bus_data(self, bus_id):
        try:
            query = f"""
                SELECT * FROM bus_data
                WHERE bus_id = '{bus_id}'
                ORDER BY timestamp DESC
                LIMIT 1
            """
            statement = SimpleStatement(query)
            result = self.session.execute(statement)
            row = result.one()
            if row:
                return row
            else:
                logger.warning(f"No data found for bus_id={bus_id}")
                return None
        except Exception as e:
            logger.error(f"Error fetching bus_data for bus_id={bus_id}: {e}")
            return None

    def get_latest_line_data(self, line_id):
        try:
            query = f"""
                SELECT * FROM line_data
                WHERE line_id = '{line_id}'
                ORDER BY timestamp DESC
                LIMIT 1
            """
            statement = SimpleStatement(query)
            result = self.session.execute(statement)
            row = result.one()
            if row:
                return row
            else:
                logger.warning(f"No data found for line_id={line_id}")
                return None
        except Exception as e:
            logger.error(f"Error fetching line_data for line_id={line_id}: {e}")
            return None

    def get_latest_circuit_data(self, circuit_name='i9_circuit'):
        try:
            query = f"""
                SELECT * FROM circuit_data
                WHERE circuit_name = '{circuit_name}'
                ORDER BY timestamp DESC
                LIMIT 1
            """
            statement = SimpleStatement(query)
            result = self.session.execute(statement)
            row = result.one()
            if row:
                return row
            else:
                logger.warning(f"No data found for circuit_name={circuit_name}")
                return None
        except Exception as e:
            logger.error(f"Error fetching circuit_data for circuit_name={circuit_name}: {e}")
            return None
        
    def get_latest_load_data(self, load_id):
        try:
            query = f"""
                SELECT * FROM load_data
                WHERE load_id = '{load_id}'
                ORDER BY timestamp DESC
                LIMIT 1
            """
            statement = SimpleStatement(query)
            result = self.session.execute(statement)
            row = result.one()
            if row:
                return row
            else:
                logger.warning(f"No data found for load_id={load_id}")
                return None
        except Exception as e:
            logger.error(f"Error fetching load_data for load_id={load_id}: {e}")
            return None
            

    def close_connection(self):
        self.cluster.shutdown()
        # logger.info("Cassandra connection closed.")

#########################
# Data Processing
#########################
NORMAL_CURRENT_HARMONICS = {
    3: (1.8, 2.2),
    5: (0.5, 0.6),
    7: (0.3, 0.4),
    11: (0.2, 0.3),
    13: (0.05, 0.1)
}

def apply_random_adjustment(value):
    """
    Applies a random adjustment to the given value within the predefined range.
    """
    adjustment = random.uniform(*RANDOM_ADJUSTMENT_RANGE)
    return value + adjustment

def calculate_instability_score(current, voltage, frequency, pf):
    return (W_CURRENT * (current / ACCEPTABLE_CURRENT) +
            W_VOLTAGE * (voltage / ACCEPTABLE_VOLTAGE) +
            W_FREQUENCY * (frequency / ACCEPTABLE_FREQUENCY) +
            W_POWER_FACTOR * (pf / ACCEPTABLE_PF))

def generate_voltage_waveform(t, rms_value, phase_shift, is_test_case_2=False):
    """
    Generates a voltage waveform based on RMS value and phase shift.
    Since data is fetched from DB, this function will be adjusted accordingly.
    """
    try:
        # Base sinusoidal waveform
        waveform = rms_value * np.sqrt(2) * np.sin(2 * np.pi * FUNDAMENTAL_FREQUENCY * t + phase_shift)
        # No need to add harmonic distortions as data comes from DB
        return waveform
    except Exception as e:
        logger.error(f"Error generating voltage waveform: {e}")
        return np.zeros_like(t)

def generate_voltage_reference(t, rms_value, phase_shift, is_test_case_2=False):
    """
    Generates a reference voltage waveform without distortions.
    """
    try:
        waveform_ref = rms_value * np.sqrt(2) * np.sin(2 * np.pi * FUNDAMENTAL_FREQUENCY * t + phase_shift)
        return waveform_ref
    except Exception as e:
        logger.error(f"Error generating voltage reference waveform: {e}")
        return np.zeros_like(t)

def generate_current_waveform(t, rms_value, phase_shift=0):
    """
    Generates a current waveform based on RMS value and phase shift.
    Since data is fetched from DB, this function will be adjusted accordingly.
    """
    try:
        # Base sinusoidal waveform
        waveform = rms_value * np.sqrt(2) * np.sin(2 * np.pi * FUNDAMENTAL_FREQUENCY * t + phase_shift)
        # No need to add harmonic distortions as data comes from DB
        return waveform
    except Exception as e:
        logger.error(f"Error generating current waveform: {e}")
        return np.zeros_like(t)

def generate_current_reference(t, rms_value, phase_shift=0):
    """
    Generates a reference current waveform without distortions.
    """
    try:
        waveform_ref = rms_value * np.sqrt(2) * np.sin(2 * np.pi * FUNDAMENTAL_FREQUENCY * t + phase_shift)
        return waveform_ref
    except Exception as e:
        logger.error(f"Error generating current reference waveform: {e}")
        return np.zeros_like(t)

def generate_frequency_variation(freq_hz):
    """
    Generates frequency variations based on the latest frequency.
    Since frequency is provided by the database, we return a constant frequency.
    """
    return np.full(SAMPLES_PER_SECOND, freq_hz)

def calculate_rocof(freqs):
    """
    Calculates Rate of Change of Frequency (ROCOF).
    Since frequency is constant, ROCOF will be zero.
    """
    return np.zeros(len(freqs) - 1)

def calculate_sequence_components(Ia, Ib, Ic):
    """
    Calculates positive, negative, and zero sequence components.
    """
    a = cmath.rect(1, 2 * math.pi / 3)
    I1 = (Ia + a * Ib + a**2 * Ic) / 3
    I2 = (Ia + a**2 * Ib + a * Ic) / 3
    I0 = (Ia + Ib + Ic) / 3
    return abs(I1), abs(I2), abs(I0)

def calculate_power(va, ia, vb, ib, vc, ic):
    """
    Calculates Total Apparent Power.
    """
    return va * ia + vb * ib + vc * ic

def calculate_reactive_power(va, ia, vb, ib, vc, ic):
    """
    Calculates Total Reactive Power.
    """
    theta = math.acos(POWER_FACTOR)
    apower = calculate_power(va, ia, vb, ib, vc, ic)
    return apower * math.sin(theta)

def calculate_real_power(va, ia, vb, ib, vc, ic):
    """
    Calculates Total Real Power.
    """
    apower = calculate_power(va, ia, vb, ib, vc, ic)
    return apower * POWER_FACTOR

def calculate_harmonics(signal, sample_rate=SAMPLES_PER_SECOND, num_harmonics=NUM_HARMONICS):
    """
    Calculates normalized harmonic magnitudes.
    Downsamples the signal to reduce computational load.
    """
    try:
        factor = 1
        signal_ds = signal[::factor]
        n = len(signal_ds)
        fft_res = np.fft.fft(signal_ds)
        fft_res = np.abs(fft_res[:n//2])
        fft_res /= n
        fft_res[1:n//2-1] *= 2
        freq_resolution = sample_rate / n
        harmonic_indices = np.round(np.arange(1, num_harmonics + 1) * FUNDAMENTAL_FREQUENCY / freq_resolution).astype(int)
        harmonic_indices = np.clip(harmonic_indices, 0, len(fft_res) - 1)
        harmonic_mags = fft_res[harmonic_indices]
        max_val = np.max(harmonic_mags)
        if max_val > 0:
            harmonic_mags /= max_val
        return harmonic_mags
    except Exception as e:
        logger.error(f"Error calculating harmonics: {e}")
        return np.zeros(NUM_HARMONICS)


def get_weather_params():
    """
    Return a small dict of weather-like parameters, each with random drift for demonstration.
    """
    # In a real system, fetch from DB or external source. We just mock here.
    temperature = 30.0 + random.uniform(-0.5, 0.5)
    humidity    = 60.0 + random.uniform(-1,1)
    precipitation = 2.0 + random.uniform(-0.1,0.1)

    return {
        'temperature': temperature,
        'humidity': humidity,
        'precipitation': precipitation
    }

def perform_wavelet_transform(voltage_signal, num_harmonics=NUM_HARMONICS):
    """
    Performs Continuous Wavelet Transform on the voltage signal.
    Downsamples the signal to reduce computational load.
    """
    try:
        # Downsample by a factor to reduce data points (e.g., from 2400 to 400)
        factor = 1
        signal_ds = voltage_signal[::factor]
        freqs = np.arange(1, num_harmonics + 1) * FUNDAMENTAL_FREQUENCY
        scales = pywt.frequency2scale('cmor1-1.5', freqs / SAMPLES_PER_SECOND)
        coeffs, _ = pywt.cwt(signal_ds, scales, 'cmor1-1.5')
        return coeffs, freqs
    except Exception as e:
        logger.error(f"Error performing wavelet transform: {e}")
        return np.zeros((NUM_HARMONICS, len(voltage_signal[::6]))), np.arange(1, num_harmonics + 1) * FUNDAMENTAL_FREQUENCY

def calculate_wavelet_energy(coeffs):
    """
    Calculates average wavelet energy across scales.
    """
    try:
        return np.mean(np.abs(coeffs) ** 2, axis=1)
    except Exception as e:
        logger.error(f"Error calculating wavelet energy: {e}")
        return np.zeros(coeffs.shape[0])

def calculate_wavelet_entropy(coeffs):
    """
    Calculates wavelet entropy.
    """
    try:
        energy = calculate_wavelet_energy(coeffs)
        total_energy = np.sum(energy)
        if total_energy == 0:
            return 0
        normalized_energy = energy / total_energy
        entropy = -np.sum(normalized_energy * np.log2(normalized_energy + 1e-12))
        return entropy
    except Exception as e:
        logger.error(f"Error calculating wavelet entropy: {e}")
        return 0

#########################
# Main Data Generation
#########################
def generate_three_phase_signals(is_test_case_2=False):
    """
    Retrieves the latest data from the Cassandra database for Bus 6 and Line 6_9,
    generates waveforms, performs harmonic and wavelet analyses, and returns
    the required metrics.

    Returns:
        va, vb, vc: Voltage waveforms for phases A, B, C (numpy arrays)
        ia, ib, ic: Current waveforms for phases A, B, C (numpy arrays)
        va_ref, vb_ref, vc_ref: Reference voltage waveforms (numpy arrays)
        ia_ref, ib_ref, ic_ref: Reference current waveforms (numpy arrays)
        freqs: Frequencies array for wavelet transform
        rocof: Rate of Change of Frequency (numpy array)
        stability_val: Stability score (float)
        we_a, ent_a: Wavelet energy and entropy for Phase A
        we_b, ent_b: Wavelet energy and entropy for Phase B
        we_c, ent_c: Wavelet energy and entropy for Phase C
        harmonic_a, harmonic_b, harmonic_c: Harmonic magnitudes for Phases A, B, C
        load_kw: Load power in kW (float)
    """
    try:
        # Initialize Cassandra Connector
        connector = CassandraConnector(
            contact_points=CASSANDRA_CONTACT_POINTS,
            port=CASSANDRA_PORT,
            keyspace=CASSANDRA_KEYSPACE
        )

        # Fetch Latest Data
        bus6_data = connector.get_latest_bus_data('bus9')
        line6_9_data = connector.get_latest_line_data('line6_9')
        circuit_data = connector.get_latest_circuit_data()
        load_data = connector.get_latest_load_data('load2')

        # Close Cassandra Connection
        connector.close_connection()

        # Validate Retrieved Data
        if not bus6_data or not line6_9_data or not circuit_data or not load_data:
            logger.error("Insufficient data fetched from Cassandra. Returning zeroed arrays.")
            zero_array = np.zeros(SAMPLES_PER_SECOND)
            return (
                zero_array, zero_array, zero_array,
                zero_array, zero_array, zero_array,
                zero_array, zero_array, zero_array,
                zero_array, zero_array, zero_array,
                np.full(SAMPLES_PER_SECOND, FUNDAMENTAL_FREQUENCY),
                np.zeros(SAMPLES_PER_SECOND - 1),
                0.0, 0.0, 0.0,
                0.0, 0.0,
                0.0, 0.0,
                np.zeros(NUM_HARMONICS), np.zeros(NUM_HARMONICS), np.zeros(NUM_HARMONICS)
            )

        # Extract Voltage Data for Bus6
        va_mag_kv = bus6_data.va_mag_kv  # in kV
        va_ang_deg = bus6_data.va_ang_deg  # in degrees
        vb_mag_kv = bus6_data.vb_mag_kv
        vb_ang_deg = bus6_data.vb_ang_deg
        vc_mag_kv = bus6_data.vc_mag_kv
        vc_ang_deg = bus6_data.vc_ang_deg
        load_kw = load_data.kw_output

        # Convert Voltage Magnitudes to V and Angles to radians
        va_mag = va_mag_kv  # Convert kV to V
        va_ang_rad = math.radians(va_ang_deg)
        vb_mag = vb_mag_kv
        vb_ang_rad = math.radians(vb_ang_deg)
        vc_mag = vc_mag_kv
        vc_ang_rad = math.radians(vc_ang_deg)

        # Extract Current Data for Line6_9
        ia_mag_a = line6_9_data.ia_mag_a  # in A
        ia_ang_deg = line6_9_data.ia_ang_deg
        ib_mag_a = line6_9_data.ib_mag_a
        ib_ang_deg = line6_9_data.ib_ang_deg
        ic_mag_a = line6_9_data.ic_mag_a
        ic_ang_deg = line6_9_data.ic_ang_deg

        # Convert Current Angles to radians
        ia_ang_rad = math.radians(ia_ang_deg)
        ib_ang_rad = math.radians(ib_ang_deg)
        ic_ang_rad = math.radians(ic_ang_deg)

        # Extract Frequency from Circuit Data
        freq_hz = circuit_data.freq_hz  # in Hz
        reac_pow_kvar = circuit_data.reac_pow_kvar  # in kVAR
        real_pow_kw = circuit_data.real_pow_kw  # in kW

        # Generate Time Array
        t = np.linspace(0, 1, SAMPLES_PER_SECOND, endpoint=False)

        # Generate Voltage Waveforms
        va = generate_voltage_waveform(t, va_mag, va_ang_rad, is_test_case_2)
        vb = generate_voltage_waveform(t, vb_mag, vb_ang_rad, is_test_case_2)
        vc = generate_voltage_waveform(t, vc_mag, vc_ang_rad, is_test_case_2)

        # Generate Reference Voltage Waveforms
        va_ref = generate_voltage_reference(t, RATED_VOLTAGE, va_ang_rad, is_test_case_2)
        vb_ref = generate_voltage_reference(t, RATED_VOLTAGE, vb_ang_rad, is_test_case_2)
        vc_ref = generate_voltage_reference(t, RATED_VOLTAGE, vc_ang_rad, is_test_case_2)

        # Generate Current Waveforms
        ia = generate_current_waveform(t, ia_mag_a, ia_ang_rad)
        ib = generate_current_waveform(t, ib_mag_a, ib_ang_rad)
        ic = generate_current_waveform(t, ic_mag_a, ic_ang_rad)

        # Generate Reference Current Waveforms
        ia_ref = generate_current_reference(t, RATED_CURRENT, ia_ang_rad)
        ib_ref = generate_current_reference(t, RATED_CURRENT, ib_ang_rad)
        ic_ref = generate_current_reference(t, RATED_CURRENT, ic_ang_rad)


        va = apply_random_adjustment(va)
        vb = apply_random_adjustment(vb)
        vc = apply_random_adjustment(vc)
        ia = apply_random_adjustment(ia)
        ib = apply_random_adjustment(ib)
        ic = apply_random_adjustment(ic)

        # Frequency Variation (Using constant frequency from database)
        freqs = generate_frequency_variation(freq_hz)
        
        # Calculate ROCOF
        rocof = calculate_rocof(freqs)

        # Perform Harmonic Analysis
        harmonic_a = calculate_harmonics(va)
        harmonic_b = calculate_harmonics(vb)
        harmonic_c = calculate_harmonics(vc)

        # Perform Wavelet Analysis
        coeffs_a, freqs_a = perform_wavelet_transform(va)
        we_a = calculate_wavelet_energy(coeffs_a)
        ent_a = calculate_wavelet_entropy(coeffs_a)

        coeffs_b, freqs_b = perform_wavelet_transform(vb)
        we_b = calculate_wavelet_energy(coeffs_b)
        ent_b = calculate_wavelet_entropy(coeffs_b)

        coeffs_c, freqs_c = perform_wavelet_transform(vc)
        we_c = calculate_wavelet_energy(coeffs_c)
        ent_c = calculate_wavelet_entropy(coeffs_c)

        # Calculate Stability Score using power data
        stability_val = calculate_instability_score(
            current=(ia_mag_a + ib_mag_a + ic_mag_a) / 3,
            voltage=(va_mag + vb_mag + vc_mag) / 3,
            frequency=freq_hz,
            pf=POWER_FACTOR  # Assuming constant PF; adjust if PF varies
        )

        return (
            va, vb, vc,
            ia, ib, ic,
            va_ref, vb_ref, vc_ref,
            ia_ref, ib_ref, ic_ref,
            freqs, rocof,
            stability_val,
            we_a, ent_a,
            we_b, ent_b,
            we_c, ent_c,
            harmonic_a, harmonic_b, harmonic_c,load_kw
        )
    except Exception as e:
        logger.error(f"Error in generate_three_phase_signals: {e}")
        zero_array = np.zeros(SAMPLES_PER_SECOND)
        return (
            zero_array, zero_array, zero_array,
            zero_array, zero_array, zero_array,
            zero_array, zero_array, zero_array,
            zero_array, zero_array, zero_array,
            np.full(SAMPLES_PER_SECOND, FUNDAMENTAL_FREQUENCY),
            np.zeros(SAMPLES_PER_SECOND - 1),
            0.0, 0.0, 0.0,
            0.0, 0.0,
            0.0, 0.0,
            np.zeros(NUM_HARMONICS), np.zeros(NUM_HARMONICS), np.zeros(NUM_HARMONICS)
        )

