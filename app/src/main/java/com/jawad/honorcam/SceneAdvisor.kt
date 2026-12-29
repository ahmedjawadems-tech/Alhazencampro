package com.jawad.honorcam

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions

/**
 * Recognises WHAT is in front of the camera so the app can SUGGEST a mode/filter/zoom.
 * It only recommends. It never changes the image and never switches anything by itself.
 */
class SceneAdvisor {

    data class Suggestion(
        val key: String, val title: String, val mode: Mode, val filterId: String?, val zoom: Float?
    )

    private class Cat(
        val key: String, val title: String, val mode: Mode, val filter: String?, val zoom: Float?,
        val words: Set<String>
    )

    private fun w(s: String) = s.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    private val cats = listOf(
        Cat("food", "Food detected: try Authentic filter", Mode.PHOTO, "authentic", null, w(
            "food,dish,cuisine,meal,pizza,cake,fruit,vegetable,dessert,baked goods,bread,breakfast,lunch,dinner," +
            "coffee,tea,drink,beverage,cocktail,wine,beer,sushi,salad,burger,sandwich,soup,pasta,noodle,rice," +
            "chocolate,cookie,ice cream,snack,fast food,meat,steak,seafood,egg,cheese,pastry,donut,pie,candy," +
            "juice,bowl,plate,tableware,dishware,recipe,ingredient,produce,apple,banana,orange,strawberry,grape," +
            "tomato,potato,mushroom,garlic,onion,pepper,lemon,watermelon,pineapple,mango,dates,nut,bakery,barbecue")),
        Cat("pet", "Pet detected: 2x helps from a distance", Mode.PHOTO, null, 2f, w(
            "dog,puppy,pet,cat,kitten,hamster,rabbit,bunny,guinea pig,parrot,pet supply,canidae,felidae," +
            "whiskers,snout,fur,labrador,poodle,bulldog,collie,terrier,siamese cat,tabby cat,bird,budgie,tortoise")),
        Cat("animal", "Animal detected: try 3x", Mode.PHOTO, null, 3f, w(
            "animal,wildlife,horse,cow,cattle,sheep,goat,camel,deer,elephant,lion,tiger,bear,monkey,giraffe," +
            "zebra,fox,wolf,squirrel,duck,goose,eagle,owl,pigeon,seagull,falcon,swan,flamingo,peacock,penguin," +
            "insect,butterfly,bee,spider,ant,beetle,dragonfly,ladybug,snake,lizard,frog,turtle,crocodile")),
        Cat("fish", "Fish detected: try 1x with Authentic", Mode.PHOTO, "authentic", 1f, w(
            "fish,aquarium,goldfish,shark,dolphin,whale,jellyfish,coral reef,marine biology,underwater,aquatic")),
        Cat("flower", "Flower detected: try Super Macro", Mode.SUPER_MACRO, null, 0.5f, w(
            "flower,petal,rose,tulip,daisy,sunflower,lily,orchid,blossom,bouquet,flowering plant,lavender," +
            "bud,pollen,plant,leaf,houseplant,succulent,cactus,moss,fern,herb,garden roses,macro photography")),
        Cat("moon", "Moon detected: try Night mode at 6x", Mode.NIGHT, null, 6f, w(
            "moon,full moon,crescent,lunar,astronomical object,celestial event,eclipse")),
        Cat("stars", "Stars detected: try Night mode", Mode.NIGHT, null, 1f, w(
            "star,stars,night sky,galaxy,milky way,constellation,astronomy,universe,space,aurora,comet,meteor")),
        Cat("night", "Dark scene: try Night mode", Mode.NIGHT, null, 1f, w(
            "night,midnight,darkness,dark,nightlife,fireworks,neon,city lights,street light,lantern,candle," +
            "lamp,light,illumination,laser,glow,bonfire,campfire,concert,stage,disco")),
        Cat("sky", "Sky detected", Mode.PHOTO, "authentic", 1f, w(
            "sky,cloud,sunset,sunrise,dusk,dawn,horizon,afterglow,atmosphere,cumulus,rainbow,fog,mist,sun," +
            "sunlight,daytime,blue,storm,lightning,haze,twilight,red sky at morning")),
        Cat("sea", "Sea detected: try Authentic filter", Mode.PHOTO, "authentic", 1f, w(
            "sea,ocean,beach,coast,shore,sand,wave,water,lake,river,pond,waterfall,bay,island,harbor,pier," +
            "sailboat,boat,ship,yacht,wind wave,swimming pool,surf,lagoon,reef,fjord,creek,stream")),
        Cat("mountain", "Mountains detected: 1x wide, try Authentic", Mode.PHOTO, "authentic", 1f, w(
            "mountain,mountainous landforms,hill,valley,cliff,canyon,rock,desert,dune,glacier,snow,volcano," +
            "peak,highland,plateau,ridge,slope,terrain,landscape,natural landscape,wilderness,cave,geology")),
        Cat("green", "Greenery detected: try Natural filter", Mode.PHOTO, "natural", 1f, w(
            "tree,forest,grass,woodland,jungle,park,garden,lawn,field,meadow,farm,crop,vegetation,foliage," +
            "bush,shrub,palm,pine,bamboo,rainforest,agriculture,orchard,vineyard,nature,leaf,branch,trunk")),
        Cat("car", "Vehicle detected", Mode.PHOTO, "authentic", 1f, w(
            "car,vehicle,automobile,sports car,suv,truck,van,bus,motorcycle,bicycle,bike,wheel,tire,motor " +
            "vehicle,land vehicle,windshield,bumper,hood,headlight,license plate,race car,jeep,pickup truck," +
            "ambulance,fire engine,police car,taxi,train,tram,airplane,aircraft,helicopter,jet,traffic")),
        Cat("traffic", "Traffic scene", Mode.PHOTO, null, 1f, w(
            "road,street,highway,intersection,traffic light,traffic sign,crosswalk,asphalt,lane,roundabout," +
            "bridge,tunnel,sidewalk,pavement,parking,parking lot,gas station,road surface,urban area,city")),
        Cat("group", "Group photo: use 1x with the grid on", Mode.PHOTO, null, 1f, w(
            "crowd,team,audience,party,wedding,ceremony,family,group,social group,community,event,festival," +
            "gathering,friendship,sports team,class,students,tourism")),
        Cat("people", "Person detected: try Portrait", Mode.PORTRAIT, null, 2f, w(
            "face,person,smile,selfie,portrait,man,woman,boy,girl,child,baby,toddler,head,hair,skin," +
            "eyebrow,eyelash,lip,beard,moustache,glasses,sunglasses,hat,cap,turban,forehead,chin,cheek," +
            "facial expression,human,people,fashion,bride,groom,hijab")),
        Cat("text", "Text/document detected: try Scan Document", Mode.SCAN_DOCUMENT, null, 1f, w(
            "text,font,document,paper,handwriting,receipt,page,book,newspaper,magazine,letter,poster,menu," +
            "invoice,form,certificate,whiteboard,blackboard,notebook,paperwork,calligraphy,pamphlet,brochure," +
            "label,sign,signage,envelope,card,ticket,map,diagram,printing,publication,paper product")),
        Cat("macro", "Close-up: try Super Macro", Mode.SUPER_MACRO, null, 0.5f, w(
            "macro,close-up,macro photography,texture,pattern,droplet,dew,jewellery,jewelry,coin,ring,watch," +
            "gemstone,diamond,button,screw,circuit,electronics,chip,keyboard,pen,pencil,needle,thread,fabric,eye"))
    )

    private val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
    @Volatile private var busy = false

    /** Analyses one preview frame. Calls [cb] on the main thread (null = nothing worth suggesting). */
    fun analyse(bmp: Bitmap, cb: (Suggestion?) -> Unit) {
        if (busy) return
        busy = true
        labeler.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { labels ->
                var best: Cat? = null
                var bestConf = 0.55f
                for (l in labels) {
                    val t = l.text.lowercase()
                    if (l.confidence < bestConf) continue
                    val c = cats.firstOrNull { t in it.words } ?: continue
                    best = c; bestConf = l.confidence
                }
                busy = false
                cb(best?.let { Suggestion(it.key, it.title, it.mode, it.filter, it.zoom) })
            }
            .addOnFailureListener { busy = false; cb(null) }
    }

    fun close() = labeler.close()
}
