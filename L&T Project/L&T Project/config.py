# config.py
# Configuration constants and endpoints

# FastAPI endpoint URLs
API_SEND_URL = "http://127.0.0.1:8000/send_message"

API_RECEIVE_URL_a = "http://127.0.0.1:8000/receive_message/app_b"
API_CLEAR_URL_a = "http://127.0.0.1:8000/clear_messages/app_b"

API_RECEIVE_URL_b = "http://127.0.0.1:8000/receive_message/app_a"
API_CLEAR_URL_b = "http://127.0.0.1:8000/clear_messages/app_a"

# Google API Key for LLM
GOOGLE_API_KEY = "AIzaSyCoRWuoO87BRvqJOCTswuvUWtaB8o8Gk3Q"

# Power system and sampling constants
FUNDAMENTAL_FREQUENCY = 50.0
RATED_VOLTAGE = 138.0         
# RATED_VOLTAGE = 230.0   
RATED_CURRENT = 0.6      
# RATED_CURRENT = 10.0

RANDOM_ADJUSTMENT_RANGE = (0.1, 0.18)

RESET_THRESHOLD = 100
SAMPLES_PER_SECOND = 2400
TIME_STEP = 1.0 / SAMPLES_PER_SECOND
NUM_HARMONICS = 32
POWER_FACTOR = 0.9

# Stability Score Weightage
W_CURRENT = 0.3
W_VOLTAGE = 0.2
W_FREQUENCY = 0.3
W_POWER_FACTOR = 0.2

# Acceptable Limits
ACCEPTABLE_CURRENT = RATED_CURRENT
ACCEPTABLE_VOLTAGE = RATED_VOLTAGE
ACCEPTABLE_FREQUENCY = FUNDAMENTAL_FREQUENCY
ACCEPTABLE_PF = POWER_FACTOR

# Multi-threshold for Load
THRESHOLD_UNDER  = 180.0
THRESHOLD_YELLOW = 280.0
THRESHOLD_ORANGE = 320.0
THRESHOLD_RED    = 360.0

baseline_temp= 30.0
baseline_hum = 60.0
baseline_prec= 2.0

# Cassandra Connection Parameters
CASSANDRA_CONTACT_POINTS = ['127.0.0.1']  # Replace with your Cassandra nodes
CASSANDRA_PORT = 9042
CASSANDRA_KEYSPACE = 'i9'
