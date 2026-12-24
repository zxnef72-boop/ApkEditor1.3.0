package tpl.blank;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public class BlankMain extends Activity {
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    TextView t = new TextView(this);
    t.setText("Halo dari template Java");
    t.setTextSize(24);
    t.setPadding(40, 120, 40, 40);
    setContentView(t);
  }
}
