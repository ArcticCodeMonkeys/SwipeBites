package avatar

import avatar.AvatarImage
import java.awt.FileDialog
import java.awt.Frame
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

actual suspend fun pickAvatarImage(): AvatarImage? {
    println("Avatar picker opened")
    val dialog = FileDialog(null as Frame?, "Choose profile photo", FileDialog.LOAD)
    dialog.isVisible = true
    val file = dialog.file ?: run {
        println("Avatar picker cancelled")
        return null
    }
    val image = ImageIO.read(java.io.File(dialog.directory, file)) ?: run {
        println("Avatar picker could not decode file: $file. Supported formats are PNG and JPEG.")
        return null
    }
    val cropSize = minOf(image.width, image.height)
    val cropX = (image.width - cropSize) / 2
    val cropY = (image.height - cropSize) / 2
    val maxDimension = 512
    val size = minOf(cropSize, maxDimension)
    val resized = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
    val graphics = resized.createGraphics()
    graphics.drawImage(
        image,
        0,
        0,
        size,
        size,
        cropX,
        cropY,
        cropX + cropSize,
        cropY + cropSize,
        null
    )
    graphics.dispose()

    return ByteArrayOutputStream().use { output ->
        ImageIO.write(resized, "jpg", output)
        val bytes = output.toByteArray()
        println(
            "Avatar cropped/compressed: ${image.width}x${image.height} -> " +
                "${size}x${size}, bytes=${bytes.size}"
        )
        AvatarImage(bytes)
    }
}
