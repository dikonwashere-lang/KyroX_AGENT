package com.kyrox.agent.runtime

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.FileNotFoundException

data class SharedFileEntry(val path:String,val name:String,val directory:Boolean,val size:Long)

class SharedFolderStorage(context:Context,treeUri:Uri) {
    private val resolver=context.contentResolver
    private val root=DocumentFile.fromTreeUri(context,treeUri)
        ?: throw IllegalArgumentException("Selected shared folder is unavailable")

    fun list(path:String="."):List<SharedFileEntry> {
        val dir=resolve(path)
        require(dir.isDirectory) { "Not a directory: $path" }
        return dir.listFiles().sortedBy { it.name?.lowercase().orEmpty() }.map {
            val name=it.name ?: "unnamed"
            val child=if(path=="." || path.isBlank()) name else "$path/$name"
            SharedFileEntry(child,name,it.isDirectory,it.length())
        }
    }

    fun read(path:String):String {
        val file=resolve(path)
        require(file.isFile) { "File not found: $path" }
        require(file.length()<=2_000_000) { "File exceeds 2 MB read limit" }
        return resolver.openInputStream(file.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: throw FileNotFoundException("Unable to open $path")
    }

    fun write(path:String,content:String):String {
        require(content.toByteArray(Charsets.UTF_8).size<=2_000_000) { "File exceeds 2 MB write limit" }
        val parts=clean(path)
        require(parts.isNotEmpty()) { "A file path is required" }
        var parent=root
        parts.dropLast(1).forEach { part ->
            parent=parent.findFile(part)?.takeIf { it.isDirectory } ?: parent.createDirectory(part)
                ?: throw IllegalStateException("Cannot create directory $part")
        }
        val name=parts.last()
        val existing=parent.findFile(name)
        val file=existing ?: parent.createFile(mime(name),name)
            ?: throw IllegalStateException("Cannot create file $name")
        require(!file.isDirectory) { "Path points to a directory" }
        resolver.openOutputStream(file.uri,"rwt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
            ?: throw IllegalStateException("Unable to write $path")
        return "Saved $path (${content.length} characters)"
    }

    private fun resolve(path:String):DocumentFile {
        val parts=clean(path)
        var current=root
        parts.forEach { part ->
            current=current.findFile(part) ?: throw FileNotFoundException("Not found: $path")
        }
        return current
    }

    private fun clean(path:String):List<String> {
        require(path.isNotBlank() && !path.startsWith("/")) { "Use a relative path inside the selected folder" }
        val parts=path.split('/').filter { it.isNotBlank() && it!="." }
        require(parts.none { it==".." || it.contains('\\') }) { "Parent traversal is blocked" }
        return parts
    }

    private fun mime(name:String)=when(name.substringAfterLast('.', "").lowercase()) {
        "txt","md","py","kt","java","js","ts","json","xml","html","css","yml","yaml","sh","toml","gradle" -> "text/plain"
        else -> "application/octet-stream"
    }
}
