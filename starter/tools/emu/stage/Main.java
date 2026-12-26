package t.stage;
import android.app.Activity; import android.content.Intent; import android.os.Bundle; import android.widget.*; import android.util.Base64;
public class Main extends Activity {
  protected void onCreate(Bundle b) { super.onCreate(b); draw(getIntent()); }
  protected void onNewIntent(Intent i) { super.onNewIntent(i); draw(i); }
  void draw(Intent i) {
    if (i.hasExtra("ask")) requestPermissions(new String[]{i.getStringExtra("ask")}, 1);
    String s = i.getStringExtra("b64") == null ? "Hello" : new String(Base64.decode(i.getStringExtra("b64"), 0), java.nio.charset.StandardCharsets.UTF_8);
    LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(40, 160, 40, 40);
    for (String x : s.split(" / ")) { TextView t = new TextView(this); t.setText(x); t.setTextSize(18); t.setPadding(0, 14, 0, 14); l.addView(t); }
    ScrollView v = new ScrollView(this); v.addView(l); setContentView(v);
  }
}
