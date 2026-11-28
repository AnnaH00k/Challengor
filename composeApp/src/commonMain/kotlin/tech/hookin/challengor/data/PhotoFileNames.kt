package tech.hookin.challengor.data

/**
 * The only file names photo storage accepts: what it writes itself (`<id>.jpg`, `<id>-thumb.jpg`,
 * and `<id>.mp4` for timelapse videos). Anything else, like `../` or an absolute path that came in
 * through an imported file, is refused before it reaches the file system.
 */
object PhotoFileNames {
    private val SAFE = Regex("^[A-Za-z0-9_-]{1,128}(-thumb)?\\.(jpg|mp4)$")

    fun isSafe(name: String): Boolean = SAFE.matches(name)
}
