package com.nuvio.tv.ui.screens.ambient

import android.net.Uri
import java.security.MessageDigest

/** A painting whose maker died long enough ago that it belongs to everyone. [file] is its name on Wikimedia Commons. */
internal class Painting(val title: String, val painter: String, val year: Int, val file: String) {
    /** Commons' own copy, 1920 pixels wide. It keeps each file in folders named after the start of its name's MD5. */
    val url: String get() {
        val md5 = MessageDigest.getInstance("MD5").digest(file.toByteArray()).joinToString("") { "%02x".format(it) }
        val name = Uri.encode(file)
        return "https://upload.wikimedia.org/wikipedia/commons/thumb/${md5[0]}/${md5.take(2)}/$name/1920px-$name"
    }
}

/** Paintings for the screensaver. Every file is marked public domain on Commons, and wide enough for a TV. */
internal object AmbientArt {
    val paintings = listOf(
        Painting("The Starry Night", "Vincent van Gogh", 1889, "Van_Gogh_-_Starry_Night_-_Google_Art_Project.jpg"),
        Painting("The Great Wave off Kanagawa", "Katsushika Hokusai", 1831, "The_Great_Wave_off_Kanagawa.jpg"),
        Painting("Impression, Sunrise", "Claude Monet", 1872, "Claude_Monet,_Impression,_soleil_levant.jpg"),
        Painting("The Hunters in the Snow", "Pieter Bruegel the Elder", 1565, "Pieter_Bruegel_the_Elder_-_Hunters_in_the_Snow_(Winter)_-_Google_Art_Project.jpg"),
        Painting("A Sunday on La Grande Jatte", "Georges Seurat", 1884, "A_Sunday_on_La_Grande_Jatte,_Georges_Seurat,_1884.jpg"),
        Painting("The Fighting Temeraire", "J. M. W. Turner", 1839, "The_Fighting_Temeraire,_JMW_Turner,_National_Gallery.jpg"),
        Painting("Rain, Steam and Speed", "J. M. W. Turner", 1844, "Turner_-_Rain,_Steam_and_Speed_-_National_Gallery_file.jpg"),
        Painting("The Hay Wain", "John Constable", 1821, "John_Constable_-_The_Hay_Wain_(1821).jpg"),
        Painting("The Night Watch", "Rembrandt", 1642, "The_Nightwatch_by_Rembrandt_-_Rijksmuseum.jpg"),
        Painting("View of Delft", "Johannes Vermeer", 1661, "Vermeer-view-of-delft.jpg"),
        Painting("Wheat Field with Cypresses", "Vincent van Gogh", 1889, "Wheat-Field-with-Cypresses-(1889)-Vincent-van-Gogh-Met.jpg"),
        Painting("Starry Night Over the Rhône", "Vincent van Gogh", 1888, "Starry_Night_Over_the_Rhone.jpg"),
        Painting("Wheatfield with Crows", "Vincent van Gogh", 1890, "Vincent_van_Gogh_-_Wheatfield_with_crows_-_Google_Art_Project.jpg"),
        Painting("Almond Blossom", "Vincent van Gogh", 1890, "Vincent_van_Gogh_-_Almond_blossom_-_Google_Art_Project.jpg"),
        Painting("The Bedroom", "Vincent van Gogh", 1888, "Vincent_van_Gogh_-_De_slaapkamer_-_Google_Art_Project.jpg"),
        Painting("Luncheon of the Boating Party", "Pierre-Auguste Renoir", 1881, "Pierre-Auguste_Renoir_-_Luncheon_of_the_Boating_Party_-_Google_Art_Project.jpg"),
        Painting("Among the Sierra Nevada, California", "Albert Bierstadt", 1868, "Albert_Bierstadt_-_Among_the_Sierra_Nevada,_California_-_Google_Art_Project.jpg"),
        Painting("The Oxbow", "Thomas Cole", 1836, "Cole_Thomas_The_Oxbow_(The_Connecticut_River_near_Northampton_1836).jpg"),
        Painting("Niagara", "Frederic Edwin Church", 1857, "Frederic_Edwin_Church_-_Niagara_Falls_-_WGA04867.jpg"),
        Painting("The Heart of the Andes", "Frederic Edwin Church", 1859, "Church_Heart_of_the_Andes.jpg"),
        Painting("Aurora Borealis", "Frederic Edwin Church", 1865, "Frederic_Edwin_Church_-_Aurora_Borealis_-_Google_Art_Project.jpg"),
        Painting("The Gulf Stream", "Winslow Homer", 1899, "Winslow_Homer_-_The_Gulf_Stream_-_Metropolitan_Museum_of_Art.jpg"),
        Painting("Breezing Up", "Winslow Homer", 1876, "Winslow_Homer_-_Breezing_Up_(A_Fair_Wind)_-_Google_Art_Project.jpg"),
        Painting("The Ninth Wave", "Ivan Aivazovsky", 1850, "Hovhannes_Aivazovsky_-_The_Ninth_Wave_-_Google_Art_Project.jpg"),
        Painting("The Sea of Ice", "Caspar David Friedrich", 1824, "Caspar_David_Friedrich_-_Das_Eismeer_-_Hamburger_Kunsthalle_-_02.jpg"),
        Painting("The Monk by the Sea", "Caspar David Friedrich", 1810, "Caspar_David_Friedrich_-_Der_Mönch_am_Meer_-_Google_Art_Project.jpg"),
        Painting("Moonrise over the Sea", "Caspar David Friedrich", 1822, "Caspar_David_Friedrich_-_Mondaufgang_am_Meer_-_Google_Art_Project.jpg"),
        Painting("The Entrance to the Grand Canal, Venice", "Canaletto", 1730, "Canaletto_-_The_Entrance_to_the_Grand_Canal,_Venice_-_Google_Art_Project.jpg"),
        Painting("Water Lilies", "Claude Monet", 1906, "Claude_Monet_-_Water_Lilies_-_Google_Art_Project.jpg"),
        Painting("The Magpie", "Claude Monet", 1869, "Claude_Monet_-_The_Magpie_-_Google_Art_Project.jpg"),
        Painting("Poppy Field", "Claude Monet", 1873, "Claude_Monet_-_Poppy_Field_-_Google_Art_Project.jpg"),
        Painting("Cliff Walk at Pourville", "Claude Monet", 1882, "Claude_Monet_-_Cliff_Walk_at_Pourville_-_Google_Art_Project.jpg"),
        Painting("Mont Sainte-Victoire", "Paul Cézanne", 1902, "Paul_Cézanne_-_Mont_Sainte-Victoire_-_Google_Art_Project.jpg"),
        Painting("The Boulevard Montmartre", "Camille Pissarro", 1897, "Camille_Pissarro_-_Boulevard_Montmartre_-_Eremitage.jpg"),
        Painting("Paris Street; Rainy Day", "Gustave Caillebotte", 1877, "Gustave_Caillebotte_-_Paris_Street;_Rainy_Day_-_Google_Art_Project.jpg"),
        Painting("The Gleaners", "Jean-François Millet", 1857, "Jean-François_Millet_-_Gleaners_-_Google_Art_Project_2.jpg"),
        Painting("Fine Wind, Clear Morning", "Katsushika Hokusai", 1831, "Katsushika_Hokusai_-_Fine_Wind,_Clear_Morning_(Gaifū_kaisei)_-_Google_Art_Project.jpg"),
        Painting("The Sun", "Edvard Munch", 1911, "Edvard_Munch_-_The_Sun_-_Google_Art_Project.jpg"),
        Painting("View of Dresden by Moonlight", "Johan Christian Dahl", 1839, "Johan_Christian_Dahl_-_View_of_Dresden_by_Moonlight_-_Google_Art_Project.jpg"),
        Painting("The Avenue at Middelharnis", "Meindert Hobbema", 1689, "Meindert_Hobbema_001.jpg")
    )

    fun slides(): List<AmbientSlide> = paintings.shuffled().map {
        AmbientSlide(id = it.file, title = it.title, backdropUrl = it.url, logoUrl = null, genres = emptyList(), painter = "${it.painter}  •  ${it.year}")
    }
}
