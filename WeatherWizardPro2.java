import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

/**
 * WeatherWizardPro2
 * - Uses Open-Meteo geocoding and forecast APIs (no API key required)
 * - Reliable regex-based parsing of JSON numeric fields
 * - Shows temperature (°C), wind speed (km/h), humidity if available, and a human-friendly weather code
 *
 * Save as WeatherWizardPro2.java
 */
public class WeatherWizardPro2 extends JFrame {
    private final JTextField cityField = new JTextField();
    private final JButton getButton = new JButton("Get Weather");
    private final JLabel cityLabel = new JLabel("City: —");
    private final JLabel tempLabel = new JLabel("Temperature: —");
    private final JLabel windLabel = new JLabel("Wind: —");
    private final JLabel humidityLabel = new JLabel("Humidity: —");
    private final JLabel conditionLabel = new JLabel("Condition: —");
    private final JLabel statusLabel = new JLabel("Enter a city and press Get Weather.");

    public WeatherWizardPro2() {
        super("Weather Wizard Pro 2");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(540, 320);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(8,8));

        JPanel top = new JPanel(new BorderLayout(6,6));
        top.setBorder(BorderFactory.createEmptyBorder(10,10,0,10));
        top.add(new JLabel("City:"), BorderLayout.WEST);
        top.add(cityField, BorderLayout.CENTER);
        top.add(getButton, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        JPanel center = new JPanel(new GridLayout(5,1,6,6));
        cityLabel.setFont(cityLabel.getFont().deriveFont(Font.BOLD, 16f));
        tempLabel.setFont(tempLabel.getFont().deriveFont(15f));
        conditionLabel.setFont(conditionLabel.getFont().deriveFont(14f));
        humidityLabel.setFont(humidityLabel.getFont().deriveFont(14f));
        windLabel.setFont(windLabel.getFont().deriveFont(14f));
        center.setBorder(BorderFactory.createEmptyBorder(10,20,10,10));
        center.add(cityLabel);
        center.add(tempLabel);
        center.add(conditionLabel);
        center.add(humidityLabel);
        center.add(windLabel);

        add(center, BorderLayout.CENTER);

        statusLabel.setBorder(BorderFactory.createEmptyBorder(0,10,10,10));
        add(statusLabel, BorderLayout.SOUTH);

        getButton.addActionListener(e -> fetchWeather());
        cityField.addActionListener(e -> fetchWeather());
    }

    private void fetchWeather() {
        final String city = cityField.getText().trim();
        if (city.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter a city name.", "Input required", JOptionPane.WARNING_MESSAGE);
            return;
        }

        setBusy(true);
        status("Resolving location for \"" + city + "\"...");

        // Run network code off EDT
        new Thread(() -> {
            try {
                // 1) Geocoding: get coordinates for city
                String geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=" + URLEncoder.encode(city, StandardCharsets.UTF_8.name()) + "&count=1&language=en&format=json";
                String geoJson = httpGet(geoUrl);
                // Try to extract latitude and longitude using regex
                Double lat = extractDouble(geoJson, "\"latitude\"\\s*:\\s*([\\-0-9\\.]+)");
                Double lon = extractDouble(geoJson, "\"longitude\"\\s*:\\s*([\\-0-9\\.]+)");
                String fullName = extractString(geoJson, "\"name\"\\s*:\\s*\"([^\"]+)\"");
                String country = extractString(geoJson, "\"country\"\\s*:\\s*\"([^\"]+)\"");

                if (lat == null || lon == null) {
                    // no result
                    SwingUtilities.invokeLater(() -> {
                        status("Location not found for: " + city);
                        displayNoData(city);
                        setBusy(false);
                    });
                    return;
                }

                final String displayName = (fullName != null ? fullName : city) + (country != null ? ", " + country : "");

                status("Fetching current weather for " + displayName + " ...");

                // 2) Get current weather
                // Request current_weather=true and also request hourly humidity to get latest humidity value if needed
                String weatherUrl = String.format(
                        "https://api.open-meteo.com/v1/forecast?latitude=%s&longitude=%s&current_weather=true&hourly=relative_humidity_2m&timezone=auto",
                        lat, lon);
                String weatherJson = httpGet(weatherUrl);

                // Extract temperature and windspeed from current_weather block
                Double temperature = extractDouble(weatherJson, "\"current_weather\"\\s*:\\s*\\{[^}]*\"temperature\"\\s*:\\s*([\\-0-9\\.]+)");
                Double windspeed = extractDouble(weatherJson, "\"current_weather\"\\s*:\\s*\\{[^}]*\"windspeed\"\\s*:\\s*([\\-0-9\\.]+)");
                String weathercode = extractString(weatherJson, "\"current_weather\"\\s*:\\s*\\{[^}]*\"weathercode\"\\s*:\\s*([0-9]+)");
                // Humidity: attempt to extract most recent hourly humidity value
                Double humidity = extractHourlyLatestDouble(weatherJson, "\"relative_humidity_2m\"\\s*:\\s*\\[([^\\]]+)\\]");

                // Build UI update on EDT
                SwingUtilities.invokeLater(() -> {
                    cityLabel.setText("City: " + displayName);
                    tempLabel.setText("Temperature: " + (temperature != null ? String.format("%.1f °C", temperature) : "—"));
                    windLabel.setText("Wind: " + (windspeed != null ? String.format("%.1f km/h", windspeed) : "—"));
                    humidityLabel.setText("Humidity: " + (humidity != null ? String.format("%.0f%%", humidity) : "—"));
                    conditionLabel.setText("Condition: " + (weathercode != null ? weatherCodeToText(weathercode) : "—"));
                    status("Updated: " + java.time.LocalTime.now().withNano(0).toString());
                    setBusy(false);
                });

            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    status("Error: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
                    displayNoData(city);
                    setBusy(false);
                });
            }
        }).start();
    }

    private void displayNoData(String city) {
        cityLabel.setText("City: " + city);
        tempLabel.setText("Temperature: —");
        windLabel.setText("Wind: —");
        humidityLabel.setText("Humidity: —");
        conditionLabel.setText("Condition: —");
    }

    private void setBusy(boolean busy) {
        SwingUtilities.invokeLater(() -> {
            getButton.setEnabled(!busy);
            cityField.setEnabled(!busy);
            if (busy) statusLabel.setText("Working...");
            // else status is set by caller
        });
    }

    private void status(String s) {
        SwingUtilities.invokeLater(() -> statusLabel.setText(s));
    }

    // Perform a simple HTTP GET and return body as string (throws IOException on non-2xx)
    private static String httpGet(String urlStr) throws IOException {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestProperty("User-Agent", "WeatherWizardPro2/1.0 (+https://open-meteo.com)");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
        if (is == null) throw new IOException("No response stream (HTTP " + code + ")");
        String body;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            body = sb.toString();
        } finally {
            conn.disconnect();
        }
        if (code < 200 || code >= 400) {
            // include body in error when helpful
            throw new IOException("HTTP " + code + " - " + (body.length() > 200 ? body.substring(0,200) + "..." : body));
        }
        return body;
    }

    // Extract first capturing group as Double using regex; returns null if not found
    private static Double extractDouble(String text, String regex) {
        Pattern p = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher m = p.matcher(text);
        if (m.find()) {
            String g = m.group(1);
            try {
                return Double.parseDouble(g);
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    // Extract first capturing group as String; returns null if not found
    private static String extractString(String text, String regex) {
        Pattern p = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher m = p.matcher(text);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    // For hourly arrays like [12,13,14,...] we try to get the last numeric value
    private static Double extractHourlyLatestDouble(String text, String regexForArray) {
        Pattern p = Pattern.compile(regexForArray, Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher m = p.matcher(text);
        if (m.find()) {
            String arrayBody = m.group(1);
            // Split by commas and scan from end for a number
            String[] parts = arrayBody.split(",");
            for (int i = parts.length - 1; i >= 0; i--) {
                String s = parts[i].trim();
                // Remove non-numeric trailing/leading chars
                s = s.replaceAll("[^0-9\\.\\-]", "");
                if (s.isEmpty()) continue;
                try {
                    return Double.parseDouble(s);
                } catch (NumberFormatException ex) {
                    // continue
                }
            }
        }
        return null;
    }

    private static String weatherCodeToText(String codeStr) {
        if (codeStr == null) return "—";
        int code;
        try { code = Integer.parseInt(codeStr.trim()); }
        catch (Exception e) { return "—"; }
        switch (code) {
            case 0: return "Clear sky";
            case 1: case 2: case 3: return "Mainly clear / partly cloudy / overcast";
            case 45: case 48: return "Fog / depositing rime fog";
            case 51: case 53: case 55: return "Drizzle";
            case 56: case 57: return "Freezing Drizzle";
            case 61: case 63: case 65: return "Rain";
            case 66: case 67: return "Freezing Rain";
            case 71: case 73: case 75: return "Snow fall";
            case 77: return "Snow grains";
            case 80: case 81: case 82: return "Rain showers";
            case 85: case 86: return "Snow showers";
            case 95: case 96: case 99: return "Thunderstorm";
            default: return "Weather code " + code;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) {}
            WeatherWizardPro2 app = new WeatherWizardPro2();
            app.setVisible(true);
        });
    }
}
