"""Vérifie que les champs lus par l'application existent toujours chez Open-Meteo."""
import json
import re
import urllib.request

source = open("app/src/main/java/fr/ciel/meteo/Net.java", encoding="utf-8").read()
query = "".join(re.findall(r'"(&(?:current|hourly|daily|timezone|forecast_days)=[^"]+)"', source))
url = "https://api.open-meteo.com/v1/forecast?latitude=48.86&longitude=2.35" + query
data = json.load(urllib.request.urlopen(url, timeout=30))
for part in ("current", "hourly", "daily"):
    for name in re.search("&%s=([^&]+)" % part, query).group(1).split(","):
        assert name in data[part], (part, name)
hours, days = data["hourly"], data["daily"]
assert len(hours["time"]) == 168 and re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d", hours["time"][0]), hours["time"][:1]
assert len(days["time"]) == 7 and re.fullmatch(r"\d{4}-\d\d-\d\d", days["time"][0]), days["time"][:1]
assert data["utc_offset_seconds"] in (3600, 7200)
search = "https://geocoding-api.open-meteo.com/v1/search?count=8&language=fr&name="
found = json.load(urllib.request.urlopen(search + "Dakar", timeout=30))["results"][0]
assert {"name", "latitude", "longitude", "country"} <= found.keys(), found
print("sans résultat :", json.load(urllib.request.urlopen(search + "zzqqxxvv", timeout=30)))
print("actuel :", data["current"])
