package com.example.engine.scene3d

import com.example.model.ModelPartNode
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

data class ParsedModel3D(
    val format: String,
    val parts: List<ModelPartNode>,
    val meshesByPartId: Map<String, TriMesh>,
    val splats: List<SplatPoint> = emptyList()
) {
    fun allMeshes(): List<TriMesh> = meshesByPartId.values.toList()
}

/**
 * Pure-Kotlin multi-format 3D model and Gaussian Splat parser:
 * - `.obj` (with `o` / `g` multi-part grouping & smart body-parent detection)
 * - `.stl` (ASCII & binary)
 * - `.ply` (ASCII mesh or 3D Gaussian Splat cloud)
 * - `.splat` (32-byte standard binary Gaussian Splat format)
 * - `.gltf` / `.glb` (JSON + optional binary buffer chunk + node parent-child hierarchy)
 */
object Model3DParser {

    private val PART_PALETTE = longArrayOf(
        0xFF60A5FA, 0xFF34D399, 0xFFF59E0B, 0xFFFB7185,
        0xFFA78BFA, 0xFF22D3EE, 0xFFFBBF24, 0xFFE879F9
    )

    fun parse(fileName: String, bytes: ByteArray): ParsedModel3D {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "obj" -> parseObj(bytes.decodeToString())
            "stl" -> parseStl(bytes)
            "ply" -> parsePly(bytes)
            "splat" -> parseSplat(bytes)
            "glb" -> parseGlb(bytes)
            "gltf" -> parseGltfJson(bytes.decodeToString(), null)
            else -> {
                // Sniff magic bytes
                val head = bytes.take(16).toByteArray().decodeToString().trim()
                when {
                    bytes.size >= 4 && readIntLE(bytes, 0) == 0x46546C67 -> parseGlb(bytes)
                    head.startsWith("ply") -> parsePly(bytes)
                    head.startsWith("{") -> parseGltfJson(bytes.decodeToString(), null)
                    head.startsWith("solid") -> parseStl(bytes)
                    else -> parseObj(bytes.decodeToString())
                }
            }
        }
    }

    /** Parses Wavefront OBJ preserving `o` / `g` named parts and parent hierarchy. */
    fun parseObj(text: String): ParsedModel3D {
        val globalVerts = ArrayList<Float>()
        val partTriangles = LinkedHashMap<String, ArrayList<IntArray>>()
        var currentPart = "body"

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val tokens = line.split(Regex("\\s+"))
            when (tokens[0]) {
                "o", "g" -> {
                    val name = tokens.drop(1).joinToString("_").ifBlank { "part_${partTriangles.size}" }
                    currentPart = name
                    partTriangles.getOrPut(currentPart) { ArrayList() }
                }
                "v" -> if (tokens.size >= 4) {
                    val x = tokens[1].toFloatOrNull() ?: 0f
                    // Convert standard Y-up OBJ into project Z-up (X=L/R, Y=depth, Z=up)
                    val yUp = tokens[2].toFloatOrNull() ?: 0f
                    val zDepth = tokens[3].toFloatOrNull() ?: 0f
                    globalVerts.add(x)
                    globalVerts.add(zDepth)
                    globalVerts.add(yUp)
                }
                "f" -> if (tokens.size >= 4) {
                    val faceVerts = tokens.drop(1).mapNotNull { tok ->
                        val vIdxStr = tok.substringBefore('/')
                        val rawIdx = vIdxStr.toIntOrNull() ?: return@mapNotNull null
                        val totalV = globalVerts.size / 3
                        val resolved = if (rawIdx < 0) totalV + rawIdx else rawIdx - 1
                        resolved.takeIf { it in 0 until totalV }
                    }
                    if (faceVerts.size >= 3) {
                        val bucket = partTriangles.getOrPut(currentPart) { ArrayList() }
                        for (i in 1 until faceVerts.size - 1) {
                            bucket.add(intArrayOf(faceVerts[0], faceVerts[i], faceVerts[i + 1]))
                        }
                    }
                }
            }
        }

        // Remove empty part buckets
        val nonEmpty = partTriangles.filter { it.value.isNotEmpty() }
        if (nonEmpty.isEmpty()) {
            val cube = Primitive3DGenerator.cube(1.0f)
            return ParsedModel3D(
                format = "OBJ",
                parts = listOf(ModelPartNode(id = "root", name = "Mesh", vertexCount = cube.vertexCount, triangleCount = cube.triangleCount)),
                meshesByPartId = mapOf("root" to cube)
            )
        }

        // Determine smart global normalization scale so multi-part models keep relative positions intact
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        for (i in 0 until globalVerts.size step 3) {
            val x = globalVerts[i]; val y = globalVerts[i + 1]; val z = globalVerts[i + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
        }
        val gcx = (minX + maxX) * 0.5f
        val gcy = (minY + maxY) * 0.5f
        val gcz = (minZ + maxZ) * 0.5f
        val span = maxOf(maxX - minX, maxY - minY, maxZ - minZ).coerceAtLeast(1e-5f)
        val scale = 1.8f / span

        val partNames = nonEmpty.keys.toList()
        val rootBodyName = detectParentPartName(partNames)

        val meshes = LinkedHashMap<String, TriMesh>()
        val parts = ArrayList<ModelPartNode>()

        partNames.forEachIndexed { idx, partName ->
            val tris = nonEmpty[partName]!!
            val remap = HashMap<Int, Int>()
            val vList = ArrayList<Float>()
            val iList = ArrayList<Int>()
            for (tri in tris) {
                for (origIdx in tri) {
                    val mapped = remap.getOrPut(origIdx) {
                        val next = vList.size / 3
                        val o = origIdx * 3
                        vList.add((globalVerts[o] - gcx) * scale)
                        vList.add((globalVerts[o + 1] - gcy) * scale)
                        vList.add((globalVerts[o + 2] - gcz) * scale)
                        next
                    }
                    iList.add(mapped)
                }
            }
            val vArr = vList.toFloatArray()
            val iArr = iList.toIntArray()
            val partColor = PART_PALETTE[idx % PART_PALETTE.size]
            val rawMesh = TriMesh(vArr, computeSmoothNormals(vArr, iArr), iArr, partColor, partId = partName)
            val pivot = rawMesh.computeCenter()
            meshes[partName] = rawMesh
            val parentId = if (partNames.size > 1 && partName != rootBodyName) rootBodyName else null
            parts.add(
                ModelPartNode(
                    id = partName,
                    name = partName,
                    parentPartId = parentId,
                    pivotX = pivot.x,
                    pivotY = pivot.y,
                    pivotZ = pivot.z,
                    localPosX = pivot.x,
                    localPosY = pivot.y,
                    localPosZ = pivot.z,
                    vertexCount = rawMesh.vertexCount,
                    triangleCount = rawMesh.triangleCount,
                    colorHex = partColor
                )
            )
        }
        return ParsedModel3D(format = "OBJ", parts = parts, meshesByPartId = meshes)
    }

    /** Parses ASCII or binary STL files. */
    fun parseStl(bytes: ByteArray): ParsedModel3D {
        val textPrefix = bytes.take(256).toByteArray().decodeToString()
        val isAscii = textPrefix.trimStart().startsWith("solid") && textPrefix.contains("facet")
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        if (isAscii) {
            bytes.decodeToString().lineSequence().forEach { line ->
                val t = line.trim()
                if (t.startsWith("vertex ")) {
                    val p = t.split(Regex("\\s+"))
                    if (p.size >= 4) {
                        val x = p[1].toFloatOrNull() ?: 0f
                        val y = p[2].toFloatOrNull() ?: 0f
                        val z = p[3].toFloatOrNull() ?: 0f
                        idx.add(verts.size / 3)
                        verts.add(x); verts.add(y); verts.add(z)
                    }
                }
            }
        } else if (bytes.size >= 84) {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val triCount = buf.getInt(80).coerceIn(0, (bytes.size - 84) / 50)
            var off = 84
            for (t in 0 until triCount) {
                off += 12 // skip normal
                for (v in 0 until 3) {
                    val x = buf.getFloat(off); val y = buf.getFloat(off + 4); val z = buf.getFloat(off + 8)
                    off += 12
                    idx.add(verts.size / 3)
                    verts.add(x); verts.add(y); verts.add(z)
                }
                off += 2 // attribute byte count
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        val mesh = if (vArr.isNotEmpty() && iArr.size >= 3) {
            TriMesh(vArr, computeSmoothNormals(vArr, iArr), iArr, PART_PALETTE[0], partId = "stl_mesh").normalizedCopy(1.8f)
        } else {
            Primitive3DGenerator.cube(1.0f)
        }
        return ParsedModel3D(
            format = "STL",
            parts = listOf(ModelPartNode(id = "stl_mesh", name = "STL Mesh", vertexCount = mesh.vertexCount, triangleCount = mesh.triangleCount)),
            meshesByPartId = mapOf("stl_mesh" to mesh)
        )
    }

    /** Parses ASCII PLY files (either triangle mesh or Gaussian Splat point cloud). */
    fun parsePly(bytes: ByteArray): ParsedModel3D {
        val full = bytes.decodeToString()
        val endHeaderIdx = full.indexOf("end_header")
        if (endHeaderIdx < 0) {
            return parseObj(full)
        }
        val header = full.substring(0, endHeaderIdx)
        val bodyStart = full.indexOf('\n', endHeaderIdx).let { if (it < 0) full.length else it + 1 }
        var vertexCount = 0
        var faceCount = 0
        val props = ArrayList<String>()
        var inVertex = false
        header.lineSequence().forEach { line ->
            val t = line.trim().split(Regex("\\s+"))
            when {
                t.size >= 3 && t[0] == "element" && t[1] == "vertex" -> {
                    vertexCount = t[2].toIntOrNull() ?: 0; inVertex = true
                }
                t.size >= 3 && t[0] == "element" && t[1] == "face" -> {
                    faceCount = t[2].toIntOrNull() ?: 0; inVertex = false
                }
                t.size >= 3 && t[0] == "property" && inVertex -> {
                    props.add(t.last())
                }
            }
        }
        val isSplat = props.any { it.startsWith("f_dc_") || it.startsWith("scale_") || it == "opacity" }
        val isBinary = header.contains("format binary_little_endian")

        if (isBinary && isSplat) {
            // Find byte offset of end_header\n
            val marker = "end_header\n".toByteArray()
            val markerAlt = "end_header\r\n".toByteArray()
            val off = indexOfBytes(bytes, marker).let { if (it >= 0) it + marker.size else indexOfBytes(bytes, markerAlt).let { a -> if (a >= 0) a + markerAlt.size else bytes.size } }
            val floatsPerVertex = props.size.coerceAtLeast(3)
            val stride = floatsPerVertex * 4
            val xIdx = props.indexOf("x").coerceAtLeast(0)
            val yIdx = props.indexOf("y").coerceAtLeast(1)
            val zIdx = props.indexOf("z").coerceAtLeast(2)
            val rIdx = props.indexOf("f_dc_0")
            val gIdx = props.indexOf("f_dc_1")
            val bIdx = props.indexOf("f_dc_2")
            val opIdx = props.indexOf("opacity")
            val sxIdx = props.indexOf("scale_0")
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val splats = ArrayList<SplatPoint>(minOf(vertexCount, 12000))
            val maxPts = minOf(vertexCount, 12000)
            for (i in 0 until maxPts) {
                val base = off + i * stride
                if (base + stride > bytes.size) break
                val x = buf.getFloat(base + xIdx * 4)
                val yUp = buf.getFloat(base + yIdx * 4)
                val zD = buf.getFloat(base + zIdx * 4)
                val r = if (rIdx >= 0) sh0ToByte(buf.getFloat(base + rIdx * 4)) else 200
                val g = if (gIdx >= 0) sh0ToByte(buf.getFloat(base + gIdx * 4)) else 210
                val b = if (bIdx >= 0) sh0ToByte(buf.getFloat(base + bIdx * 4)) else 235
                val op = if (opIdx >= 0) sigmoid(buf.getFloat(base + opIdx * 4)) else 0.85f
                val sc = if (sxIdx >= 0) exp(buf.getFloat(base + sxIdx * 4).coerceIn(-6f, 0f)) else 0.045f
                val argb = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
                splats.add(SplatPoint(x, zD, yUp, sc, sc, sc, argb, op))
            }
            return ParsedModel3D(
                format = "PLY_SPLAT",
                parts = listOf(ModelPartNode(id = "splat_cloud", name = "Gaussian Splats", vertexCount = splats.size)),
                meshesByPartId = emptyMap(),
                splats = splats
            )
        }

        // ASCII PLY mesh or splats
        val lines = full.substring(bodyStart).lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val xIdx = props.indexOf("x").coerceAtLeast(0)
        val yIdx = props.indexOf("y").coerceAtLeast(1)
        val zIdx = props.indexOf("z").coerceAtLeast(2)
        val rIdx = props.indexOfFirst { it == "red" || it == "f_dc_0" }
        val gIdx = props.indexOfFirst { it == "green" || it == "f_dc_1" }
        val bIdx = props.indexOfFirst { it == "blue" || it == "f_dc_2" }

        val verts = ArrayList<Float>()
        val splats = ArrayList<SplatPoint>()
        val actualV = minOf(vertexCount, lines.size)
        for (i in 0 until actualV) {
            val tok = lines[i].split(Regex("\\s+"))
            if (tok.size < 3) continue
            val x = tok.getOrNull(xIdx)?.toFloatOrNull() ?: 0f
            val y = tok.getOrNull(yIdx)?.toFloatOrNull() ?: 0f
            val z = tok.getOrNull(zIdx)?.toFloatOrNull() ?: 0f
            if (isSplat || faceCount == 0) {
                val r = tok.getOrNull(rIdx)?.toFloatOrNull()?.let { if (it > 1.5f) it.toInt() else sh0ToByte(it) }?.coerceIn(0, 255) ?: 210
                val g = tok.getOrNull(gIdx)?.toFloatOrNull()?.let { if (it > 1.5f) it.toInt() else sh0ToByte(it) }?.coerceIn(0, 255) ?: 220
                val b = tok.getOrNull(bIdx)?.toFloatOrNull()?.let { if (it > 1.5f) it.toInt() else sh0ToByte(it) }?.coerceIn(0, 255) ?: 240
                val argb = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
                splats.add(SplatPoint(x, z, y, 0.05f, 0.05f, 0.05f, argb, 0.85f))
            } else {
                verts.add(x); verts.add(z); verts.add(y)
            }
        }
        if (faceCount == 0 && splats.isNotEmpty()) {
            return ParsedModel3D(
                format = "PLY_SPLAT",
                parts = listOf(ModelPartNode(id = "splat_cloud", name = "Gaussian Splats", vertexCount = splats.size)),
                meshesByPartId = emptyMap(),
                splats = splats
            )
        }
        val indices = ArrayList<Int>()
        for (f in 0 until minOf(faceCount, (lines.size - actualV).coerceAtLeast(0))) {
            val tok = lines[actualV + f].split(Regex("\\s+"))
            val cnt = tok.firstOrNull()?.toIntOrNull() ?: 0
            if (cnt >= 3 && tok.size >= 1 + cnt) {
                val i0 = tok[1].toIntOrNull() ?: continue
                for (k in 2 until cnt) {
                    val i1 = tok[k].toIntOrNull() ?: continue
                    val i2 = tok[k + 1].toIntOrNull() ?: continue
                    indices.add(i0); indices.add(i1); indices.add(i2)
                }
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = indices.toIntArray()
        val mesh = if (vArr.isNotEmpty() && iArr.size >= 3) {
            TriMesh(vArr, computeSmoothNormals(vArr, iArr), iArr, PART_PALETTE[0], partId = "ply_mesh").normalizedCopy(1.8f)
        } else Primitive3DGenerator.cube(1.0f)
        return ParsedModel3D(
            format = "PLY",
            parts = listOf(ModelPartNode(id = "ply_mesh", name = "PLY Mesh", vertexCount = mesh.vertexCount, triangleCount = mesh.triangleCount)),
            meshesByPartId = mapOf("ply_mesh" to mesh),
            splats = splats
        )
    }

    /** Parses standard 32-byte binary `.splat` Gaussian Splat files. */
    fun parseSplat(bytes: ByteArray): ParsedModel3D {
        val recordSize = 32
        val count = minOf(bytes.size / recordSize, 15000)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val splats = ArrayList<SplatPoint>(count)
        for (i in 0 until count) {
            val o = i * recordSize
            val x = buf.getFloat(o)
            val yUp = buf.getFloat(o + 4)
            val zD = buf.getFloat(o + 8)
            val sx = buf.getFloat(o + 12).coerceIn(0.005f, 0.5f)
            val sy = buf.getFloat(o + 16).coerceIn(0.005f, 0.5f)
            val sz = buf.getFloat(o + 20).coerceIn(0.005f, 0.5f)
            val r = bytes[o + 24].toInt() and 0xFF
            val g = bytes[o + 25].toInt() and 0xFF
            val b = bytes[o + 26].toInt() and 0xFF
            val a = (bytes[o + 27].toInt() and 0xFF) / 255f
            val argb = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
            splats.add(SplatPoint(x, zD, yUp, sx, sy, sz, argb, a.coerceIn(0.05f, 1f)))
        }
        return ParsedModel3D(
            format = "SPLAT",
            parts = listOf(ModelPartNode(id = "splat_cloud", name = "Gaussian Splat Cloud", vertexCount = splats.size)),
            meshesByPartId = emptyMap(),
            splats = splats
        )
    }

    /** Parses binary glTF 2.0 (`.glb`) extracting JSON + BIN chunk and node hierarchy. */
    fun parseGlb(bytes: ByteArray): ParsedModel3D {
        if (bytes.size < 20) return parseGltfJson("{}", null)
        val magic = readIntLE(bytes, 0)
        if (magic != 0x46546C67) return parseGltfJson(bytes.decodeToString(), null)
        val totalLen = readIntLE(bytes, 8).coerceAtMost(bytes.size)
        var offset = 12
        var jsonText = "{}"
        var binChunk: ByteArray? = null
        while (offset + 8 <= totalLen) {
            val chunkLen = readIntLE(bytes, offset)
            val chunkType = readIntLE(bytes, offset + 4)
            offset += 8
            if (offset + chunkLen > bytes.size) break
            when (chunkType) {
                0x4E4F534A -> jsonText = bytes.copyOfRange(offset, offset + chunkLen).decodeToString()
                0x004E4942 -> binChunk = bytes.copyOfRange(offset, offset + chunkLen)
            }
            offset += chunkLen
        }
        return parseGltfJson(jsonText, binChunk)
    }

    /** Parses glTF 2.0 JSON node tree (preserving parent-child hierarchy & mesh primitives). */
    fun parseGltfJson(jsonText: String, binChunk: ByteArray?): ParsedModel3D {
        val root = runCatching { Json.parseToJsonElement(jsonText) as? JsonObject }.getOrNull() ?: run {
            val fallback = Primitive3DGenerator.cube(1.0f)
            return ParsedModel3D(
                format = "GLTF",
                parts = listOf(ModelPartNode(id = "root", name = "Model", vertexCount = fallback.vertexCount, triangleCount = fallback.triangleCount)),
                meshesByPartId = mapOf("root" to fallback)
            )
        }
        val nodes = root["nodes"] as? JsonArray
        val meshesJson = root["meshes"] as? JsonArray
        val accessors = root["accessors"] as? JsonArray
        val bufferViews = root["bufferViews"] as? JsonArray
        val parentMap = HashMap<Int, Int>()
        if (nodes != null) {
            for (i in nodes.indices) {
                val children = (nodes[i] as? JsonObject)?.get("children") as? JsonArray ?: continue
                for (c in children) {
                    c.jsonPrimitive.intOrNull?.let { parentMap[it] = i }
                }
            }
        }
        val parts = ArrayList<ModelPartNode>()
        val meshMap = LinkedHashMap<String, TriMesh>()
        if (nodes != null && nodes.isNotEmpty()) {
            for (i in nodes.indices) {
                val node = nodes[i] as? JsonObject ?: continue
                val name = node["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "part_$i"
                val id = "${i}_${name.replace(Regex("[^a-zA-Z0-9_]"), "_")}"
                val parentIdx = parentMap[i]
                val parentId = parentIdx?.let { pIdx ->
                    val pObj = nodes.getOrNull(pIdx) as? JsonObject
                    val pName = pObj?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "part_$pIdx"
                    "${pIdx}_${pName.replace(Regex("[^a-zA-Z0-9_]"), "_")}"
                }
                val trans = node["translation"] as? JsonArray
                val tx = trans?.getOrNull(0)?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f
                val ty = trans?.getOrNull(2)?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f // Z->Y depth
                val tz = trans?.getOrNull(1)?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f // Y->Z up
                val meshIdx = node["mesh"]?.jsonPrimitive?.intOrNull ?: -1
                val color = PART_PALETTE[i % PART_PALETTE.size]
                val extractedMesh = if (meshIdx >= 0 && binChunk != null && meshesJson != null && accessors != null && bufferViews != null) {
                    extractGltfMesh(meshesJson.getOrNull(meshIdx) as? JsonObject, accessors, bufferViews, binChunk, color, id)
                } else null
                val finalMesh = extractedMesh ?: Primitive3DGenerator.cube(0.55f, color).copy(partId = id)
                meshMap[id] = finalMesh
                parts.add(
                    ModelPartNode(
                        id = id,
                        name = name,
                        parentPartId = parentId,
                        pivotX = tx, pivotY = ty, pivotZ = tz,
                        localPosX = tx, localPosY = ty, localPosZ = tz,
                        vertexCount = finalMesh.vertexCount,
                        triangleCount = finalMesh.triangleCount,
                        colorHex = color
                    )
                )
            }
        }
        if (parts.isEmpty()) {
            val cube = Primitive3DGenerator.cube(1.0f)
            return ParsedModel3D(
                format = if (binChunk != null) "GLB" else "GLTF",
                parts = listOf(ModelPartNode(id = "root", name = "glTF Model", vertexCount = cube.vertexCount, triangleCount = cube.triangleCount)),
                meshesByPartId = mapOf("root" to cube)
            )
        }
        return ParsedModel3D(
            format = if (binChunk != null) "GLB" else "GLTF",
            parts = parts,
            meshesByPartId = meshMap
        )
    }

    private fun extractGltfMesh(
        meshJson: JsonObject?,
        accessors: JsonArray,
        bufferViews: JsonArray,
        bin: ByteArray,
        colorHex: Long,
        partId: String
    ): TriMesh? {
        val prim = (meshJson?.get("primitives") as? JsonArray)?.getOrNull(0) as? JsonObject ?: return null
        val posAccIdx = (prim["attributes"] as? JsonObject)?.get("POSITION")?.jsonPrimitive?.intOrNull ?: -1
        if (posAccIdx < 0) return null
        val posAcc = accessors.getOrNull(posAccIdx) as? JsonObject ?: return null
        val posBvIdx = posAcc["bufferView"]?.jsonPrimitive?.intOrNull ?: -1
        val posBv = bufferViews.getOrNull(posBvIdx) as? JsonObject ?: return null
        val posCount = posAcc["count"]?.jsonPrimitive?.intOrNull ?: 0
        val posOffset = (posBv["byteOffset"]?.jsonPrimitive?.intOrNull ?: 0) +
            (posAcc["byteOffset"]?.jsonPrimitive?.intOrNull ?: 0)
        if (posCount <= 0 || posOffset + posCount * 12 > bin.size) return null

        val buf = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        val verts = FloatArray(posCount * 3)
        for (i in 0 until posCount) {
            val o = posOffset + i * 12
            val x = buf.getFloat(o)
            val yUp = buf.getFloat(o + 4)
            val zD = buf.getFloat(o + 8)
            verts[i * 3] = x
            verts[i * 3 + 1] = zD
            verts[i * 3 + 2] = yUp
        }
        val indAccIdx = prim["indices"]?.jsonPrimitive?.intOrNull ?: -1
        val indices = if (indAccIdx >= 0) {
            val iAcc = accessors.getOrNull(indAccIdx) as? JsonObject ?: return null
            val iBvIdx = iAcc["bufferView"]?.jsonPrimitive?.intOrNull ?: -1
            val iBv = bufferViews.getOrNull(iBvIdx) as? JsonObject ?: return null
            val iCount = iAcc["count"]?.jsonPrimitive?.intOrNull ?: 0
            val iOff = (iBv["byteOffset"]?.jsonPrimitive?.intOrNull ?: 0) +
                (iAcc["byteOffset"]?.jsonPrimitive?.intOrNull ?: 0)
            val compType = iAcc["componentType"]?.jsonPrimitive?.intOrNull ?: 5123
            IntArray(iCount) { k ->
                when (compType) {
                    5121 -> bin.getOrNull(iOff + k)?.toInt()?.and(0xFF) ?: 0
                    5125 -> if (iOff + k * 4 + 4 <= bin.size) buf.getInt(iOff + k * 4) else 0
                    else -> if (iOff + k * 2 + 2 <= bin.size) buf.getShort(iOff + k * 2).toInt() and 0xFFFF else 0
                }.coerceIn(0, posCount - 1)
            }
        } else {
            IntArray(posCount) { it }
        }
        if (indices.size < 3) return null
        return TriMesh(verts, computeSmoothNormals(verts, indices), indices, colorHex, partId = partId)
    }

    private fun detectParentPartName(names: List<String>): String {
        val priorityKeywords = listOf("body", "chassis", "hull", "frame", "root", "main", "base", "torso", "fuselage")
        for (kw in priorityKeywords) {
            names.firstOrNull { it.lowercase().contains(kw) }?.let { return it }
        }
        return names.first()
    }

    private fun sh0ToByte(dc: Float): Int = (((0.5f + 0.28209479f * dc) * 255f).toInt()).coerceIn(0, 255)
    private fun sigmoid(x: Float): Float = (1f / (1f + exp(-x.coerceIn(-12f, 12f))))

    private fun readIntLE(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun indexOfBytes(data: ByteArray, pattern: ByteArray): Int {
        outer@ for (i in 0..(data.size - pattern.size)) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
