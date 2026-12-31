package com.cynorra.loadly.model;

import org.json.JSONObject;

import java.util.Objects;

public class Load {
    public final String id;
    public final String title;
    public final String description;
    public final String originCity;
    public final String originCountry;
    public final String destinationCity;
    public final String destinationCountry;
    public final double weightTon;
    public final Double price;
    public final String requiredTruckType;
    public final String loadType;
    public final String createdAt;
    public final String shipperName;
    public final boolean shipperVerified;
    public final double shipperRating;

    public Load(String id, String title, String description, String originCity, String originCountry,
                 String destinationCity, String destinationCountry, double weightTon, Double price,
                 String requiredTruckType, String loadType, String createdAt,
                 String shipperName, boolean shipperVerified, double shipperRating) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.originCity = originCity;
        this.originCountry = originCountry;
        this.destinationCity = destinationCity;
        this.destinationCountry = destinationCountry;
        this.weightTon = weightTon;
        this.price = price;
        this.requiredTruckType = requiredTruckType;
        this.loadType = loadType;
        this.createdAt = createdAt;
        this.shipperName = shipperName;
        this.shipperVerified = shipperVerified;
        this.shipperRating = shipperRating;
    }

    public static Load fromJson(JSONObject o) {
        JSONObject shipper = o.optJSONObject("shipper");
        String shipperName = null;
        boolean shipperVerified = false;
        double shipperRating = 0;
        if (shipper != null) {
            shipperName = shipper.optString("company_name", null);
            if (shipperName == null || shipperName.isEmpty() || shipperName.equals("null")) {
                shipperName = shipper.optString("full_name", null);
            }
            shipperVerified = shipper.optBoolean("is_verified", false);
            shipperRating = shipper.optDouble("rating", 0);
        }
        Double price = o.isNull("price") ? null : o.optDouble("price");
        double weight = o.optDouble("weight_ton", 0);
        // Both scraper paths fill in 24 when the actual weight is unknown.
        org.json.JSONArray tags = o.optJSONArray("tags");
        if (weight == 24 && tags != null) {
            for (int i = 0; i < tags.length(); i++) {
                if ("scraped".equals(tags.optString(i))) {
                    weight = 0;
                    break;
                }
            }
        }
        return new Load(
                o.optString("id"),
                o.optString("title"),
                o.optString("description", null),
                o.optString("origin_city"),
                o.optString("origin_country"),
                o.optString("destination_city"),
                o.optString("destination_country"),
                weight,
                price,
                o.optString("required_truck_type", null),
                o.optString("load_type", null),
                o.optString("created_at"),
                shipperName,
                shipperVerified,
                shipperRating
        );
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("title", title);
            o.put("description", description);
            o.put("origin_city", originCity);
            o.put("origin_country", originCountry);
            o.put("destination_city", destinationCity);
            o.put("destination_country", destinationCountry);
            o.put("weight_ton", weightTon);
            if (price != null) o.put("price", price);
            else o.put("price", JSONObject.NULL);
            o.put("required_truck_type", requiredTruckType);
            o.put("load_type", loadType);
            o.put("created_at", createdAt);
            JSONObject shipper = new JSONObject();
            shipper.put("company_name", shipperName);
            shipper.put("is_verified", shipperVerified);
            shipper.put("rating", shipperRating);
            o.put("shipper", shipper);
        } catch (Exception ignored) {
        }
        return o;
    }

    // Used by LoadAdapter's DiffUtil callback to detect real content changes
    // (e.g. a re-fetch where only the price changed) vs. an identical re-fetch.
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Load)) return false;
        Load other = (Load) o;
        return Double.compare(weightTon, other.weightTon) == 0
                && shipperVerified == other.shipperVerified
                && Double.compare(shipperRating, other.shipperRating) == 0
                && Objects.equals(id, other.id)
                && Objects.equals(title, other.title)
                && Objects.equals(description, other.description)
                && Objects.equals(originCity, other.originCity)
                && Objects.equals(originCountry, other.originCountry)
                && Objects.equals(destinationCity, other.destinationCity)
                && Objects.equals(destinationCountry, other.destinationCountry)
                && Objects.equals(price, other.price)
                && Objects.equals(requiredTruckType, other.requiredTruckType)
                && Objects.equals(loadType, other.loadType)
                && Objects.equals(createdAt, other.createdAt)
                && Objects.equals(shipperName, other.shipperName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, title, description, originCity, originCountry, destinationCity,
                destinationCountry, weightTon, price, requiredTruckType, loadType, createdAt,
                shipperName, shipperVerified, shipperRating);
    }
}
