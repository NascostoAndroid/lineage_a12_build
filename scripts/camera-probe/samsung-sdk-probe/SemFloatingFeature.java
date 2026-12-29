package com.samsung.android.feature;
import java.io.FileInputStream;
import java.util.HashMap;
import java.util.Map;
import org.xmlpull.v1.XmlPullParser;
// Process-local reader for the A125M feature configuration supplied with the test.
public final class SemFloatingFeature {
    private static final SemFloatingFeature INSTANCE = new SemFloatingFeature();
    private final Map<String,String> values = new HashMap<>();
    private SemFloatingFeature() {
        try (FileInputStream input = new FileInputStream("/data/local/tmp/a12-samsung-sdk/floating_feature.xml")) {
            XmlPullParser parser = android.util.Xml.newPullParser(); parser.setInput(input, "UTF-8");
            for (int event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
                if (event == XmlPullParser.START_TAG && parser.getName().startsWith("SEC_FLOATING_FEATURE_")) {
                    String name = parser.getName(); values.put(name, parser.nextText());
                }
            }
        } catch (Exception error) { throw new IllegalStateException("Cannot read A125M feature configuration", error); }
    }
    public static SemFloatingFeature getInstance() { return INSTANCE; }
    public String getString(String name) { return getString(name, ""); }
    public String getString(String name, String fallback) { String value = values.get(name); return value == null ? fallback : value; }
    public boolean getBoolean(String name) { return getBoolean(name, false); }
    public boolean getBoolean(String name, boolean fallback) { String value = values.get(name); return value == null ? fallback : Boolean.parseBoolean(value); }
    public int getInt(String name) { return getInt(name, -1); }
    public int getInt(String name, int fallback) { try { return Integer.parseInt(getString(name)); } catch (NumberFormatException error) { return fallback; } }
}
