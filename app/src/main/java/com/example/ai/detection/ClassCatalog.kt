package com.example.ai.detection

import org.json.JSONObject

/**
 * Extensible obstacle catalog with category-specific hazard weights and synonyms
 * so general-purpose detectors and custom YOLO models map cleanly to SightGuard categories.
 */
object ClassCatalog {

    data class ObstacleCategory(
        val canonicalName: String,
        val riskWeight: Float,
        val aliases: Set<String>
    )

    val defaultCategories: List<ObstacleCategory> = listOf(
        ObstacleCategory("Person", 1.25f, setOf("person", "pedestrian", "human", "man", "woman", "child")),
        ObstacleCategory("Vehicle", 1.60f, setOf("vehicle", "car", "automobile", "van", "suv", "taxi")),
        ObstacleCategory("Motorcycle", 1.60f, setOf("motorcycle", "motorbike", "scooter", "moped")),
        ObstacleCategory("Bus", 1.65f, setOf("bus", "coach", "shuttle")),
        ObstacleCategory("Truck", 1.65f, setOf("truck", "lorry", "pickup")),
        ObstacleCategory("Bicycle", 1.45f, setOf("bicycle", "bike", "cyclist")),
        ObstacleCategory("Stairs", 1.55f, setOf("stairs", "staircase", "steps", "escalator")),
        ObstacleCategory("Pole", 1.30f, setOf("pole", "post", "bollard", "lamp post", "street light", "pillar", "column")),
        ObstacleCategory("Traffic sign", 1.15f, setOf("traffic sign", "street sign", "stop sign", "sign", "traffic light")),
        ObstacleCategory("Door", 1.15f, setOf("door", "doorway", "gate", "entrance")),
        ObstacleCategory("Wall", 1.20f, setOf("wall", "barrier", "fence", "railing")),
        ObstacleCategory("Chair", 1.05f, setOf("chair", "armchair", "stool", "seat")),
        ObstacleCategory("Table", 1.10f, setOf("table", "desk", "counter")),
        ObstacleCategory("Bench", 1.10f, setOf("bench", "park bench")),
        ObstacleCategory("Tree", 1.15f, setOf("tree", "trunk", "bush", "shrub")),
        ObstacleCategory("Animal", 1.25f, setOf("animal", "dog", "cat", "bird", "pet")),
        ObstacleCategory("Suitcase", 1.10f, setOf("suitcase", "luggage", "baggage")),
        ObstacleCategory("Backpack", 1.00f, setOf("backpack", "bag", "handbag")),
        ObstacleCategory("Potted plant", 1.00f, setOf("potted plant", "plant", "flowerpot", "houseplant"))
    )

    private var customMappings: Map<String, String> = emptyMap()

    fun canonicalCategoryNames(): List<String> = defaultCategories.map { it.canonicalName }

    fun normalizeLabel(rawLabel: String): String {
        val cleaned = rawLabel.trim().lowercase()
        customMappings[cleaned]?.let { return it }

        for (cat in defaultCategories) {
            if (cat.canonicalName.lowercase() == cleaned || cleaned in cat.aliases) {
                return cat.canonicalName
            }
        }
        // Check partial contains for compound labels like "office chair" or "wooden door"
        for (cat in defaultCategories) {
            if (cat.aliases.any { alias -> cleaned.contains(alias) }) {
                return cat.canonicalName
            }
        }
        // Preserve custom or unknown object labels cleanly capitalized rather than discarding them
        return rawLabel.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            .ifBlank { "Obstacle" }
    }

    fun riskWeightFor(label: String): Float {
        val normalized = normalizeLabel(label).lowercase()
        return defaultCategories.firstOrNull { it.canonicalName.lowercase() == normalized }?.riskWeight ?: 1.10f
    }

    fun isHighMotionHazard(label: String): Boolean {
        val normalized = normalizeLabel(label)
        return normalized in setOf("Vehicle", "Motorcycle", "Bus", "Truck", "Bicycle", "Person")
    }

    /**
     * Loads optional user-supplied JSON class mapping overrides: { "0": "Stairs", "curb": "Wall" }
     */
    fun loadCustomMappingJson(jsonText: String) {
        val parsed = mutableMapOf<String, String>()
        val obj = JSONObject(jsonText)
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.optString(key)
            if (value.isNotBlank()) {
                parsed[key.trim().lowercase()] = value.trim()
            }
        }
        customMappings = parsed
    }
}
