package avatar

import avatar.AvatarImage
actual suspend fun pickAvatarImage(): AvatarImage? {
    println("Avatar picker is not implemented for Android")
    return null
}
