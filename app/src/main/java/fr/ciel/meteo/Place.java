package fr.ciel.meteo;

import org.json.JSONException;
import org.json.JSONObject;

/** Une ville. La position du téléphone est la ville dont l'identifiant est HERE. */
final class Place {
    static final String HERE = "here";

    final String id;
    final String name;
    final double latitude;
    final double longitude;

    Place(String id, String name, double latitude, double longitude) {
        this.id = id;
        this.name = name;
        // À environ 1 km près : assez pour la météo, sans donner une adresse.
        this.latitude = Math.round(latitude * 100) / 100.0;
        this.longitude = Math.round(longitude * 100) / 100.0;
    }

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("id", id).put("name", name).put("latitude", latitude).put("longitude", longitude);
    }

    static Place fromJson(JSONObject json) throws JSONException {
        return new Place(json.getString("id"), json.getString("name"), json.getDouble("latitude"), json.getDouble("longitude"));
    }
}
