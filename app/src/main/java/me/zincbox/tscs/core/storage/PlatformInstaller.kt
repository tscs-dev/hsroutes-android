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

    /**
     * Whether app-generated BCS/BCT filenames for this installer start with '.' so shared
     * storage file pickers hide them. The dot is a deployment policy, not part of the
     * FilenameCodec format; user-supplied import names are never governed by this flag.
     */
    val hidesFiles: Boolean

    /**
     * Publishes [source] under [targetFileName]. Existing target entries are cleared first
     * (break-before-make); see [ExternalWorkspace.moveAtomically] for the FUSE normalization
     * constraint that makes rename-over-existing unsafe for BCS filenames.
     */
    suspend fun install(source: File, targetFileName: String): File

    /** Deletes [file] from the platform directory. */
    suspend fun uninstall(file: File): Boolean
}

/**
 * Default installer that replaces a file in a flat target directory via the
 * break-before-make [ExternalWorkspace.moveAtomically] helper.
 */
class DirectoryMoveInstaller(
    override val platform: GamePlatform,
    override val hidesFiles: Boolean,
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
