#!/bin/bash
set -e
apt update
apt install -y xvfb x11vnc novnc websockify python3-tk python3-pygame openbox
P=/sdcard/EditorPlugins
mkdir -p $P/gui-tk $P/jalan-gui
cat > $P/gui-tk/vnc.sh << 'VNC'
#!/bin/bash
pkill Xvfb; pkill x11vnc; pkill websockify; pkill openbox
trap 'kill $(jobs -p) 2>/dev/null; pkill Xvfb; pkill x11vnc; pkill openbox' INT TERM EXIT
Xvfb :1 -screen 0 540x640x24 >/dev/null 2>&1 &
sleep 1
x11vnc -display :1 -nopw -forever -shared -noshm -rfbport 5900 -quiet >/dev/null 2>&1 &
DISPLAY=:1 openbox >/dev/null 2>&1 &
sleep 1
DISPLAY=:1 python3 "$1" &
websockify --web /usr/share/novnc 6080 localhost:5900 2>/dev/null
VNC
cat > $P/gui-tk/demo.py << 'DEMO'
import tkinter as tk
r = tk.Tk()
r.title("Demo tkinter")
r.geometry("480x600")
n = tk.IntVar(value=0)
tk.Label(r, textvariable=n, font=("Arial", 72)).pack(pady=40)
tk.Button(r, text="Tambah", font=("Arial", 24), command=lambda: n.set(n.get() + 1)).pack()
r.mainloop()
DEMO
cat > $P/gui-tk/plugin.json << 'PJ1'
{"nama": "Demo tkinter (VNC)", "perintah": "bash {plugin}/vnc.sh {plugin}/demo.py", "buka": "http://127.0.0.1:6080/vnc.html?autoconnect=true&resize=scale", "tunggu": 3500}
PJ1
cat > $P/jalan-gui/plugin.json << 'PJ2'
{"nama": "Jalankan file ini (GUI VNC)", "perintah": "bash /sdcard/EditorPlugins/gui-tk/vnc.sh {file}", "buka": "http://127.0.0.1:6080/vnc.html?autoconnect=true&resize=scale", "tunggu": 3500}
PJ2
echo "SELESAI. Di editor: menu > Muat ulang."
