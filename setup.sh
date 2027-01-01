#!/bin/bash
set -e
apt update
apt install -y xvfb x11vnc novnc websockify python3-tk python3-pygame openbox default-jdk
P=/sdcard/EditorPlugins
mkdir -p $P/gui-tk $P/jalan-gui
cat > $P/gui-tk/vnc.sh << 'VNC'
#!/bin/bash
pkill Xvfb; pkill x11vnc; pkill websockify; pkill openbox
trap 'kill $(jobs -p) 2>/dev/null; pkill Xvfb; pkill x11vnc; pkill openbox' INT TERM EXIT
Xvfb :1 -screen 0 540x640x24 >/dev/null 2>&1 &
sleep 1
x11vnc -display :1 -nopw -forever -shared -noshm -localhost -rfbport 5900 -quiet >/dev/null 2>&1 &
DISPLAY=:1 openbox >/dev/null 2>&1 &
sleep 1
DISPLAY=:1 python3 "$1" &
websockify --web /usr/share/novnc 127.0.0.1:6080 localhost:5900 2>/dev/null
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
mkdir -p $P/gui-java $P/jalan-java
cat > $P/gui-java/vnc_java.sh << 'JVNC'
#!/bin/bash
pkill Xvfb; pkill x11vnc; pkill websockify; pkill openbox
trap 'kill $(jobs -p) 2>/dev/null; pkill Xvfb; pkill x11vnc; pkill openbox' INT TERM EXIT
rm -rf /tmp/jcls; mkdir -p /tmp/jcls
Xvfb :1 -screen 0 540x640x24 >/dev/null 2>&1 &
sleep 1
x11vnc -display :1 -nopw -forever -shared -noshm -localhost -rfbport 5900 -quiet >/dev/null 2>&1 &
export _JAVA_AWT_WM_NONREPARENTING=1
DISPLAY=:1 openbox >/dev/null 2>&1 &
( javac -sourcepath "$(dirname "$1")" -d /tmp/jcls "$1" && DISPLAY=:1 java -cp /tmp/jcls "$(basename "$1" .java)" ) &
websockify --web /usr/share/novnc 127.0.0.1:6080 localhost:5900 2>/dev/null
JVNC
cat > $P/gui-java/MainFrame.java << 'JMAIN'
import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionListener;

public class MainFrame extends JFrame {
    static final Color BG = new Color(0x232a3b), KARTU = new Color(0x2e364a), AKSEN = new Color(0x1e88e5);
    final JTextField depan = isian(), belakang = isian();
    final JLabel salam = new JLabel(" ");

    MainFrame() {
        super("Welcome");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(BG);
        p.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        p.add(label("First Name"));
        p.add(depan);
        p.add(Box.createVerticalStrut(16));
        p.add(label("Last Name"));
        p.add(belakang);
        p.add(Box.createVerticalStrut(24));
        salam.setForeground(Color.WHITE);
        salam.setFont(new Font("SansSerif", Font.BOLD, 20));
        salam.setAlignmentX(0f);
        p.add(salam);
        p.add(Box.createVerticalGlue());
        JPanel baris = new JPanel(new GridLayout(1, 2, 12, 0));
        baris.setOpaque(false);
        baris.setAlignmentX(0f);
        baris.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        baris.add(tombol("OK", e -> salam.setText("Hello " + depan.getText() + " " + belakang.getText())));
        baris.add(tombol("Clear", e -> {
            depan.setText("");
            belakang.setText("");
            salam.setText(" ");
        }));
        p.add(baris);
        setContentPane(p);
        setSize(540, 640);
        setLocation(0, 0);
    }

    static JTextField isian() {
        JTextField f = new JTextField();
        f.setFont(new Font("SansSerif", Font.PLAIN, 18));
        f.setBackground(KARTU);
        f.setForeground(Color.WHITE);
        f.setCaretColor(Color.WHITE);
        f.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        f.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        f.setAlignmentX(0f);
        return f;
    }

    static JLabel label(String t) {
        JLabel l = new JLabel(t);
        l.setForeground(new Color(0xB8C0D0));
        l.setFont(new Font("SansSerif", Font.BOLD, 14));
        l.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        l.setAlignmentX(0f);
        return l;
    }

    static JButton tombol(String t, ActionListener a) {
        JButton b = new JButton(t);
        b.setBackground(AKSEN);
        b.setForeground(Color.WHITE);
        b.setFont(new Font("SansSerif", Font.BOLD, 16));
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setOpaque(true);
        b.addActionListener(a);
        return b;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }
}
JMAIN
cat > $P/gui-java/plugin.json << 'PJ3'
{"nama": "Demo Java Swing (VNC)", "perintah": "bash {plugin}/vnc_java.sh {plugin}/MainFrame.java", "buka": "http://127.0.0.1:6080/vnc.html?autoconnect=true&resize=scale", "tunggu": 3500}
PJ3
cat > $P/jalan-java/plugin.json << 'PJ4'
{"nama": "Jalankan file ini (Java Swing VNC)", "perintah": "bash /sdcard/EditorPlugins/gui-java/vnc_java.sh {file}", "buka": "http://127.0.0.1:6080/vnc.html?autoconnect=true&resize=scale", "tunggu": 3500}
PJ4
echo "SELESAI. Di editor: menu > Muat ulang."
