package me.zincbox.tscs.core.storage

import me.zincbox.tscs.core.common.GamePlatform
import java.io.File
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class HmmsimInstaller

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LegacyInstaller

/**
 * Abstracts the final deployment of a verified `.zip` pack into its
 * platform-specific target directory. Currently both H2 and HL use
 * directory-move semantics; the interface allows future replacement
 * (e.g. a ContentProvider-based installer for Hmmsim Legacy).
 */
interface PlatformInstaller {
    val platform: GamePlatform

    /** Atomically moves [source] into the platform directory under [targetFileName]. */
    suspend fun install(source: File, targetFileName: String): File

    /** Deletes [file] from the platform directory. */
    suspend fun uninstall(file: File): Boolean
}

/**
 * Default installer that moves files into a flat target directory via
 * [ExternalWorkspace.moveAtomically].
 */
class DirectoryMoveInstaller(
    override val platform: GamePlatform,
    private val targetDirProvider: () -> File,
    private val workspace: ExternalWorkspace,
) : PlatformInstaller {

    override suspend fun install(source: File, targetFileName: String): File {
        val target = File(targetDirProvider(), targetFileName)
        workspace.moveAtomically(source, target)
        return target
    }

    override suspend fun uninstall(file: File): Boolean = file.delete()
}
