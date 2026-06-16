package models;

import java.util.ArrayList;
import java.util.List;

public class Network {
    public String ssid = "", bssid = "", auth = "", encryption = "";
    public String signal = "", channel = "", radioType = "", networkType = "";
    public int    riskScore = 0;
    public String riskLevel = "LOW";
    public String status    = "";
    public String vendor    = "Unknown";
    public double contextSim = -1;   // STAPA RF-context Jaccard vs enrollment (-1 = n/a)
    public List<String> warnings = new ArrayList<>();
}
