import socket

# Define your target (Test localhost 19132 first, then try the playit link)
TARGET_IP = "127.0.0.1"
TARGET_PORT = 19132

# Hex payload for a standard RakNet Unconnected Ping packet
# Includes the magic bytes Geyser expects to see
payload = bytes.fromhex("01000000000000000000ffff00fefefefefdfdfdfd12345678")

# Open a raw UDP socket configuration lane
sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
sock.settimeout(3.0)

try:
    print(f"Sending RakNet ping to {TARGET_IP}:{TARGET_PORT}...")
    sock.sendto(payload, (TARGET_IP, TARGET_PORT))
    data, addr = sock.recvfrom(1024)
    print("\n[SUCCESS] Received response from Geyser engine!")
    print(f"Raw Reply Payload Data:\n{data}")
except socket.timeout:
    print("\n[FAILURE] Connection timed out. Packets are dropping.")
finally:
    sock.close()
