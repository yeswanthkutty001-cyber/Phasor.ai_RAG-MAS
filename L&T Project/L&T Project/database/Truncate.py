from cassandra.cluster import Cluster

# Connect to the Cassandra cluster
cluster = Cluster(['127.0.0.1'])  # Replace with your Cassandra cluster IP
session = cluster.connect('i9')  # Replace with your keyspace name

# List of tables to truncate
tables = ['line_data', 'bus_data', 'circuit_data', 'generator_data', 'transformer_data', 'load_data', 'capacitor_data', 'reactor_data', 'misc_data', 'communication_logs', 'sequence_logs']

# Truncate each table
for table in tables:
    try:
        session.execute(f"TRUNCATE {table};")
        print(f"Table {table} truncated successfully.")
    except Exception as e:
        print(f"Error truncating table {table}: {e}")

# Close the connection
cluster.shutdown()
