package com.future.setup.ui

// Made by phone-transfer/design/src/app_assets.py from the 3D renders. Places are in the pixels of the 640 by 960 screen.

/** Where a cropped picture sits on the screen. */
class Place(val x: Float, val y: Float, val w: Float, val h: Float, val corner: Float = 0f)

object Art {
    val glow = Place(0f, 0f, 640f, 960f)
    val pairIphone = Place(51f, 223f, 238f, 485f)
    val pickIphone = Place(142f, 208f, 362f, 534f)
    val pairAndroid = Place(47f, 200f, 246f, 508f)
    val pickAndroid = Place(141f, 185f, 364f, 558f)
    val pairNokia = Place(82f, 302f, 171f, 408f)
    val pickNokia = Place(143f, 291f, 359f, 451f)
    val pairNavi = Place(78f, 273f, 180f, 436f)
    val pickNavi = Place(142f, 261f, 360f, 482f)
    val pairNew = Place(373f, 229f, 198f, 479f)
    val cable = Place(151f, 702f, 338f, 109f)
    val closeNokia = Place(93f, 0f, 547f, 631f)
    val closeNavi = Place(0f, 0f, 640f, 631f)
    // The displays of the phones in the pictures
    val pairIphoneScreen = Place(60.9f, 233.0f, 214.7f, 464.9f, 32.6f)
    val pairAndroidScreen = Place(57.0f, 210.5f, 222.7f, 487.3f, 18.1f)
    val pairNokiaScreen = Place(105.6f, 353.3f, 123.5f, 97.5f, 2.6f)
    val pairNaviScreen = Place(94.5f, 303.1f, 146.0f, 188.2f, 2.6f)
    val pairNewScreen = Place(391.2f, 257.8f, 161.2f, 241.9f, 3.9f)
    val closeNokiaScreen = Place(153.3f, 88.1f, 333.3f, 263.1f, 7.0f)
    val closeNaviScreen = Place(155.7f, 75.2f, 328.6f, 423.5f, 5.8f)
}
