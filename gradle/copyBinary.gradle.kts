import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.FileSystemOperations
import javax.inject.Inject

tasks.register<Copy>("copyTypeshed") {
    val hashFile = file(".git/modules/typeshed/refs/heads/main")
    if (hashFile.exists()) {
        val commitHash = hashFile.readText().trim()
        val targetFile = file("typeshed/odools_commit_hash.txt")
        targetFile.writeText(commitHash)
    }

    val typeshedDir = file("src/main/resources/typeshed")
    doFirst {
        if (typeshedDir.exists()) {
            typeshedDir.deleteRecursively()
        }
    }

    from("typeshed")
    into("src/main/resources/typeshed")
}

// Download Odoo type stubs from https://github.com/odoo-ide/odoo-stubs (one branch per version).
// Versions 14-18 land at odoo-stubs/{version}/ for versioned user access.
// v18 is also placed in additional_stubs/odoo/odoo/ so odoo-ls auto-loads it as a fallback
// (two-level layout mirrors the lxml convention used by odoo-ls stubs directories).
// ZIPs are cached in build/odoo-stubs-cache/ so repeated local builds stay fast.
// The task is skipped when its output directories are already populated (e.g. by the CI step).
abstract class CopyOdooStubsTask @Inject constructor(
    private val fs: FileSystemOperations,
    private val archives: ArchiveOperations
) : DefaultTask() {

    @get:OutputDirectory
    val outputBase = project.layout.projectDirectory.dir("src/main/resources/odoo-stubs")

    @get:OutputDirectory
    val additionalStubsOdoo = project.layout.projectDirectory.dir("src/main/resources/additional_stubs/odoo")

    @get:Internal
    val cacheDir = project.layout.buildDirectory.dir("odoo-stubs-cache")

    @TaskAction
    fun run() {
        val outBase = outputBase.asFile
        val addOdoo = additionalStubsOdoo.asFile
        val cache  = cacheDir.get().asFile

        outBase.deleteRecursively()
        addOdoo.deleteRecursively()
        cache.mkdirs()

        for (version in 14..18) {
            val branchName = "$version.0"
            val zipFile = cache.resolve("odoo-stubs-$branchName.zip")

            if (!zipFile.exists()) {
                logger.lifecycle("Downloading odoo-stubs branch $branchName...")
                java.net.URI("https://github.com/odoo-ide/odoo-stubs/archive/refs/heads/$branchName.zip")
                    .toURL().openStream().use { src -> zipFile.outputStream().use { dst -> src.copyTo(dst) } }
            }

            val versionDir = outBase.resolve("$version")
            fs.copy {
                from(archives.zipTree(zipFile)) {
                    include("odoo-stubs-$branchName/odoo-stubs/**")
                    eachFile {
                        relativePath = RelativePath(true, *relativePath.segments.drop(2).toTypedArray())
                    }
                    includeEmptyDirs = false
                }
                into(versionDir)
            }
        }

        // v18 also in additional_stubs/odoo/odoo/ for odoo-ls auto-loading
        fs.copy {
            from(outBase.resolve("18"))
            into(addOdoo.resolve("odoo"))
        }
    }
}

tasks.register<CopyOdooStubsTask>("copyOdooStubs") {
    onlyIf {
        val out = outputBase.asFile
        !out.exists() || out.listFiles().isNullOrEmpty()
    }
}
