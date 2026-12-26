package com.interli.plural.core

import android.content.Context
import android.graphics.Color
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.interli.plural.CustomField
import com.interli.plural.DiaryNote
import com.interli.plural.FrontSession
import com.interli.plural.Group
import com.interli.plural.Person
import com.interli.plural.features.member.MemberHelper
import com.interli.plural.features.relations.NodeType
import com.interli.plural.features.relations.RelationEdge
import com.interli.plural.features.relations.RelationEnvironment
import com.interli.plural.features.relations.RelationNode
import com.interli.plural.features.subsystem.SubsystemGroup
import com.interli.plural.features.subsystem.SubsystemMember
import java.time.Instant
import java.time.OffsetDateTime
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

class BerryTreeImporter(private val context: Context) {
    data class Result(
        val members: Int,
        val fronts: Int,
        val notes: Int,
        val fields: Int,
        val groups: Int,
        val relationships: Int
    )

    private val gson = Gson()

    fun import(uri: android.net.Uri): Result {
        val json = context.contentResolver.openInputStream(uri)
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: error("Could not read the selected file.")

        val root = JsonParser.parseString(json).asJsonObject
        require(root.string("app").equals("BerryTree", ignoreCase = true)) {
            "This file is not a BerryTree export."
        }

        val people = MemberHelper.loadAllPeople(context)
        val peopleBySourceId = mutableMapOf<String, Person>()
        var memberCount = 0

        root.array("members").forEach { source ->
            val sourceId = source.string("id")
            if (sourceId.isBlank()) return@forEach

            val manualId = "berrytree:$sourceId"
            val person = people.firstOrNull { it.manualId == manualId }
                ?: Person(manualId = manualId).also { people.add(it) }

            person.name = source.string("display_name")
                .ifBlank { source.string("name") }
                .ifBlank { "Unknown" }

            person.profileInfo = listOf(
                source.string("pronouns").takeIf { it.isNotBlank() }?.let { "Pronouns: $it" },
                source.string("role").takeIf { it.isNotBlank() }?.let { "Role: $it" },
                source.string("description").takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString("\n")

            person.profileColor = source.string("color").toColor(person.profileColor)
            person.isArchived = source.boolean("archived")

            source.string("avatar").takeIf { it.isNotBlank() }?.let {
                person.profilePictureUri = it
            }

            peopleBySourceId[sourceId] = person
            memberCount++
        }

        val fieldCount = importCustomFields(root, peopleBySourceId)
        val groupCount = importFolders(root, people, peopleBySourceId)
        importSubsystems(root, peopleBySourceId)
        MemberHelper.savePeople(context, people)

        val frontCount = importFronts(root, peopleBySourceId)
        val noteCount = importJournal(root, peopleBySourceId)
        val relationshipCount = importRelationships(root, peopleBySourceId)

        return Result(
            members = memberCount,
            fronts = frontCount,
            notes = noteCount,
            fields = fieldCount,
            groups = groupCount,
            relationships = relationshipCount
        )
    }

    private fun importCustomFields(
        root: JsonObject,
        peopleBySourceId: Map<String, Person>
    ): Int {
        val prefs = context.getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)
        val existing = gson.fromJson(
            prefs.getString("custom_fields", "[]"),
            Array<CustomField>::class.java
        )?.toMutableList() ?: mutableListOf()

        val templates = root.array("field_templates")
        val templateById = templates.associateBy { it.string("id") }

        templates.forEach { template ->
            val sourceId = template.string("id")
            val name = template.string("label")
            if (sourceId.isBlank() || name.isBlank()) return@forEach

            val fieldId = "berrytree-field:$sourceId"
            val field = existing.firstOrNull { it.id == fieldId }
                ?: CustomField(id = fieldId, name = name).also { existing.add(it) }

            field.name = name
        }

        var importedValues = 0

        root.array("members").forEach memberLoop@ { sourceMember ->
            val person = peopleBySourceId[sourceMember.string("id")] ?: return@memberLoop

            sourceMember.array("custom_fields").forEach fieldLoop@ { sourceValue ->
                val templateId = sourceValue.string("template_id")
                val template = templateById[templateId]
                val label = sourceValue.string("label")
                    .ifBlank { template?.string("label").orEmpty() }
                if (label.isBlank()) return@fieldLoop

                val fieldId = if (templateId.isNotBlank()) {
                    "berrytree-field:$templateId"
                } else {
                    val duplicateIndex = sourceMember.array("custom_fields")
                        .takeWhile { it !== sourceValue }
                        .count { it.string("label") == label }
                    "berrytree-field-label:${label.lowercase()}:$duplicateIndex"
                }

                if (existing.none { it.id == fieldId }) {
                    existing.add(CustomField(id = fieldId, name = label))
                }

                val value = sourceValue["value"].toDisplayText()
                if (value.isNotBlank()) {
                    person.safeCustomFields[fieldId] = value
                    importedValues++
                }
            }
        }

        prefs.edit().putString("custom_fields", gson.toJson(existing)).apply()
        return importedValues
    }

    private fun importFolders(
        root: JsonObject,
        people: List<Person>,
        peopleBySourceId: Map<String, Person>
    ): Int {
        val prefs = context.getSharedPreferences("my_app", Context.MODE_PRIVATE)
        val groups = gson.fromJson(
            prefs.getString("groups_list", "[]"),
            Array<Group>::class.java
        )?.toMutableList() ?: mutableListOf()

        val sourceFolders = root.array("folders")
        val sourceToGroupId = sourceFolders.associate {
            it.string("id") to "berrytree-folder:${it.string("id")}"
        }

        sourceFolders.forEach { folder ->
            val sourceId = folder.string("id")
            val name = folder.string("name")
            if (sourceId.isBlank() || name.isBlank()) return@forEach

            val id = sourceToGroupId[sourceId] ?: return@forEach
            if (groups.none { it.id == id }) {
                groups.add(
                    Group(
                        id = id,
                        name = name,
                        parentGroupId = sourceToGroupId[folder.string("parent_id")],
                        color = folder.string("color").toColor(-3355444)
                    )
                )
            }
        }

        root.array("members").forEach { source ->
            val person = peopleBySourceId[source.string("id")] ?: return@forEach
            val folderIds = mutableListOf<String>()
            source.string("folder_id").takeIf { it.isNotBlank() }?.let(folderIds::add)
            source.array("folder_ids").forEach { folderIds.add(it.asStringOrEmpty()) }

            folderIds.mapNotNull(sourceToGroupId::get).forEach { groupId ->
                if (groupId !in person.safeGroupIds) person.safeGroupIds.add(groupId)
            }
        }

        prefs.edit().putString("groups_list", gson.toJson(groups)).apply()
        return sourceFolders.size
    }

    private fun importSubsystems(
        root: JsonObject,
        peopleBySourceId: Map<String, Person>
    ) {
        val prefs = context.getSharedPreferences("my_app", Context.MODE_PRIVATE)
        val existing = gson.fromJson(
            prefs.getString("subsystem_data", "[]"),
            Array<SubsystemGroup>::class.java
        )?.toMutableList() ?: mutableListOf()

        root.array("sub_systems").forEach { source ->
            val sourceId = source.string("id")
            val name = source.string("name")
            if (sourceId.isBlank() || name.isBlank()) return@forEach

            val id = "berrytree-subsystem:$sourceId"
            if (existing.any { it.id == id }) return@forEach

            val members = source.array("member_ids").mapNotNull { memberId ->
                val person = peopleBySourceId[memberId.asStringOrEmpty()] ?: return@mapNotNull null
                SubsystemMember(
                    id = person.id,
                    personId = person.id,
                    name = person.name,
                    profileColor = person.profileColor
                )
            }.toMutableList()

            existing.add(
                SubsystemGroup(
                    id = id,
                    name = name,
                    members = members,
                    profileColor = source.string("color").toColor(-6934396)
                )
            )
        }

        prefs.edit().putString("subsystem_data", gson.toJson(existing)).apply()
    }

    private fun importFronts(
        root: JsonObject,
        peopleBySourceId: Map<String, Person>
    ): Int {
        val prefs = context.getSharedPreferences("my_app", Context.MODE_PRIVATE)
        val sessions = gson.fromJson(
            prefs.getString("sessions_list", "[]"),
            Array<FrontSession>::class.java
        )?.toMutableList() ?: mutableListOf()

        val statusNames = root.array("custom_statuses").associate {
            it.string("id") to it.string("name")
        }

        var added = 0
        root.array("front_entries").forEach { source ->
            val person = peopleBySourceId[source.string("member_id")] ?: return@forEach
            val start = source["started_at"].toTimestamp()
            if (start <= 0L) return@forEach

            val end = source["ended_at"].toTimestamp().takeIf { it > 0L }
            val note = source.string("note").takeIf { it.isNotBlank() }
            val role = source.string("status_label")
                .ifBlank { statusNames[source.string("custom_status_id")].orEmpty() }
                .takeIf { it.isNotBlank() }

            val exists = sessions.any {
                it.personId == person.id &&
                        it.startTime == start &&
                        it.endTime == end
            }
            if (!exists) {
                sessions.add(
                    FrontSession(
                        personName = person.name,
                        startTime = start,
                        endTime = end,
                        personId = person.id,
                        note = note,
                        frontPercentage = null,
                        frontRole = role
                    )
                )
                added++
            }
        }

        prefs.edit().putString("sessions_list", gson.toJson(sessions)).apply()
        return added
    }

    private fun importJournal(
        root: JsonObject,
        peopleBySourceId: Map<String, Person>
    ): Int {
        val prefs = context.getSharedPreferences("my_app", Context.MODE_PRIVATE)
        val notes = gson.fromJson(
            prefs.getString("diary_notes", "[]"),
            Array<DiaryNote>::class.java
        )?.toMutableList() ?: mutableListOf()

        var added = 0
        root.array("journal").forEach { source ->
            val sourceId = source.string("id")
            val body = source.string("body")
            if (sourceId.isBlank() || body.isBlank()) return@forEach

            val noteId = "berrytree-note:$sourceId"
            if (notes.any { it.id == noteId }) return@forEach

            val linkedIds = source.array("member_ids")
                .mapNotNull { peopleBySourceId[it.asStringOrEmpty()]?.id }
                .toMutableList()

            source.string("member_id").takeIf { it.isNotBlank() }
                ?.let { peopleBySourceId[it]?.id }
                ?.let { if (it !in linkedIds) linkedIds.add(it) }

            notes.add(
                DiaryNote(
                    id = noteId,
                    title = source.string("title").ifBlank { body.take(60) },
                    content = body,
                    timestamp = source["created_at"].toTimestamp()
                        .takeIf { it > 0L } ?: System.currentTimeMillis(),
                    linkedMemberIds = linkedIds
                )
            )
            added++
        }

        prefs.edit().putString("diary_notes", gson.toJson(notes)).apply()
        return added
    }

    private fun importRelationships(
        root: JsonObject,
        peopleBySourceId: Map<String, Person>
    ): Int {
        val relationships = root.array("relationships")
        if (relationships.isEmpty()) return 0

        val prefs = context.getSharedPreferences("my_app", Context.MODE_PRIVATE)
        val environments = gson.fromJson(
            prefs.getString("relations_environments", "[]"),
            Array<RelationEnvironment>::class.java
        )?.toMutableList() ?: mutableListOf()

        val environment = environments.firstOrNull { it.name == "BerryTree" }
            ?: RelationEnvironment(name = "BerryTree").also { environments.add(it) }

        fun nodeFor(person: Person): RelationNode {
            return environment.data.nodes.firstOrNull { it.memberId == person.id }
                ?: RelationNode(
                    id = "berrytree-member:${person.id}",
                    type = NodeType.MEMBER,
                    name = person.name,
                    color = person.profileColor,
                    memberId = person.id,
                    x = 500f + environment.data.nodes.size * 40f,
                    y = 500f + environment.data.nodes.size * 30f
                ).also { environment.data.nodes.add(it) }
        }

        var added = 0
        relationships.forEach { source ->
            val sourceId = source.string("id")
            val left = peopleBySourceId[source.string("member_a_id")] ?: return@forEach
            val right = peopleBySourceId[source.string("member_b_id")] ?: return@forEach
            if (left.id == right.id) return@forEach

            val edgeId = "berrytree-relation:$sourceId"
            if (environment.data.edges.any { it.id == edgeId }) return@forEach

            environment.data.edges.add(
                RelationEdge(
                    id = edgeId,
                    nodeIds = mutableListOf(nodeFor(left).id, nodeFor(right).id),
                    tag = source.string("type").ifBlank { "Relationship" },
                    note = source.string("note").takeIf { it.isNotBlank() }
                )
            )
            added++
        }

        prefs.edit().putString("relations_environments", gson.toJson(environments)).apply()
        return added
    }

    private fun JsonObject.array(name: String): List<JsonObject> =
        getAsJsonArray(name)?.mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject }
            ?: emptyList()

    private fun JsonObject.string(name: String): String {
        val value = get(name) ?: return ""
        return if (value.isJsonPrimitive) value.asString else ""
    }

    private fun JsonObject.boolean(name: String): Boolean =
        get(name)?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false

    private fun JsonElement?.asStringOrEmpty(): String =
        this?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun JsonElement?.toDisplayText(): String {
        if (this == null || isJsonNull) return ""

        val elementToRead = if (isJsonPrimitive && asJsonPrimitive.isString) {
            val rawText = asString
            val trimmed = rawText.trim()

            if (!trimmed.startsWith("{")) return rawText

            runCatching {
                JsonParser.parseString(trimmed.replace("\\:", ":"))
            }.getOrNull() ?: return rawText
        } else {
            this
        }

        if (!elementToRead.isJsonObject) {
            return elementToRead.toString()
        }

        val blocks = elementToRead.asJsonObject.getAsJsonArray("blocks")
            ?: return elementToRead.toString()

        return blocks.mapNotNull { blockElement ->
            if (!blockElement.isJsonObject) return@mapNotNull null

            val block = blockElement.asJsonObject
            val data = block.getAsJsonObject("data")
                ?: return@mapNotNull null

            when (block.string("type")) {
                "paragraph", "header", "quote" ->
                    data.string("text").takeIf { it.isNotBlank() }

                "list" -> {
                    val items = data.getAsJsonArray("items")
                    items?.mapNotNull { item ->
                        item.asStringOrEmpty().takeIf { it.isNotBlank() }
                    }?.joinToString("\n")?.takeIf { it.isNotBlank() }
                }

                "image" -> {
                    val url = data.getAsJsonObject("file")
                        ?.string("url")
                        ?.replace("\\:", ":")
                        .orEmpty()

                    url.takeIf { it.isNotBlank() }?.let { "![]($it)" }
                }

                else -> data.string("text").takeIf { it.isNotBlank() }
            }
        }.joinToString("\n")
    }

    private fun JsonElement?.toTimestamp(): Long {
        if (this == null || isJsonNull) return 0L
        if (isJsonPrimitive && asJsonPrimitive.isNumber) {
            val value = asLong
            return if (value < 10_000_000_000L) value * 1000L else value
        }

        val value = asStringOrEmpty()
        if (value.isBlank()) return 0L

        return try {
            Instant.parse(value).toEpochMilli()
        } catch (_: Exception) {
            try {
                OffsetDateTime.parse(value).toInstant().toEpochMilli()
            } catch (_: Exception) {
                try {
                    LocalDateTime.parse(value)
                        .atZone(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                } catch (_: Exception) {
                    0L
                }
            }
        }
    }

    private fun String.toColor(fallback: Int): Int =
        try {
            Color.parseColor(this)
        } catch (_: Exception) {
            fallback
        }
}