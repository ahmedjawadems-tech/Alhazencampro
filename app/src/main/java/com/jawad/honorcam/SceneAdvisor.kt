package com.jawad.honorcam

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions

/**
 * Recognises WHAT is in front of the camera so the app can SUGGEST a mode, zoom and the
 * standard exposure settings photographers use for that kind of subject.
 * It only recommends. It never changes the image and never switches anything by itself.
 */
class SceneAdvisor {

    /** Standard starting settings for a scene. These are camera settings only, never image edits. */
    data class Preset(
        val ev: Float? = null,
        val hdr: Tri? = null,
        val af: Int? = null,      // 0 continuous, 1 single, 2 manual (infinity)
        val wb: Int? = null,      // 0 auto, 1 incandescent, 2 fluorescent, 3 daylight, 4 cloudy
        val note: String
    )

    data class Suggestion(
        val key: String, val icon: String, val title: String, val mode: Mode,
        val filterId: String?, val zoom: Float?, val preset: Preset? = null
    )

    private class Cat(
        val key: String, val icon: String, val title: String, val mode: Mode,
        val filter: String?, val zoom: Float?, val preset: Preset, val words: Set<String>
    )

    private fun w(s: String) = s.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    private fun c(key: String, icon: String, title: String, mode: Mode, filter: String?, zoom: Float?, p: Preset, words: String) =
        Cat(key, icon, title, mode, filter, zoom, p, w(words))

    private val cats = listOf(
        // ---------------- food and drink
        c("food", "\uD83C\uDF7D\uFE0F", "Food", Mode.PHOTO, "authentic", 1f, Preset(ev = 0.3f, af = 1, note = "EV +0.3, single AF, no flash. Soft side light, shoot slightly from above."),
            "food,dish,cuisine,meal,pizza,breakfast,lunch,dinner,sushi,salad,burger,sandwich,soup,pasta,noodle,rice,meat,steak,seafood,egg,cheese,fast food,barbecue,kebab,curry,bowl,plate,tableware,dishware,recipe,ingredient,comfort food,junk food,finger food,staple food,brunch,takeaway"),
        c("dessert", "\uD83C\uDF70", "Dessert", Mode.PHOTO, "natural", 1f, Preset(ev = 0.3f, af = 1, note = "EV +0.3, single AF. Tap the front edge of the dessert."),
            "cake,dessert,baked goods,bread,pastry,donut,pie,cookie,chocolate,ice cream,candy,sweetness,biscuit,cupcake,muffin,waffle,pancake,bakery,confectionery,sugar,frozen dessert,baking,icing,macaron"),
        c("drink", "\u2615", "Drink", Mode.PHOTO, "natural", 1f, Preset(ev = 0f, af = 1, note = "Single AF. Keep the glass edge sharp and avoid glare."),
            "coffee,tea,drink,beverage,cocktail,wine,beer,juice,water bottle,cup,mug,glass,drinkware,bottle,smoothie,milk,soft drink,espresso,latte,whisky,liquor"),
        c("fruit", "\uD83C\uDF4E", "Fruit and vegetables", Mode.PHOTO, "authentic", 1f, Preset(ev = 0.3f, af = 1, note = "EV +0.3, single AF, daylight colour."),
            "fruit,vegetable,produce,apple,banana,orange,strawberry,grape,tomato,potato,mushroom,garlic,onion,pepper,lemon,watermelon,pineapple,mango,dates,nut,carrot,cucumber,berry,citrus,peach,pear,cherry,avocado,pumpkin,corn,market"),
        // ---------------- animals
        c("cat", "\uD83D\uDC31", "Cat", Mode.PHOTO, null, 2f, Preset(ev = 0f, hdr = Tri.OFF, af = 0, note = "Continuous AF at 2x. Hold the shutter for a burst, get down to eye level."),
            "cat,kitten,felidae,whiskers,siamese cat,tabby cat,small to medium-sized cats,domestic short-haired cat,persian cat,maine coon"),
        c("dog", "\uD83D\uDC36", "Dog", Mode.PHOTO, null, 2f, Preset(ev = 0f, hdr = Tri.OFF, af = 0, note = "Continuous AF at 2x. Burst for moving dogs, focus on the eyes."),
            "dog,puppy,canidae,labrador,poodle,bulldog,collie,terrier,retriever,german shepherd,husky,dog breed,pet,snout,fur,carnivore,companion dog,hound,chihuahua,spaniel"),
        c("bird", "\uD83D\uDC26", "Bird", Mode.PHOTO, null, 6f, Preset(ev = 0f, hdr = Tri.OFF, af = 0, note = "Continuous AF at 6x, burst. Use 1/1000 s or faster in daylight."),
            "bird,parrot,budgie,eagle,owl,pigeon,seagull,falcon,swan,flamingo,peacock,penguin,duck,goose,sparrow,hawk,beak,feather,wing,crow,hummingbird,chicken,rooster,ostrich,pelican,stork,dove"),
        c("wildlife", "\uD83E\uDD81", "Wildlife", Mode.PHOTO, null, 3f, Preset(ev = 0f, hdr = Tri.OFF, af = 0, note = "Continuous AF at 3x. Keep your distance and shoot a burst."),
            "animal,wildlife,elephant,lion,tiger,bear,monkey,giraffe,zebra,fox,wolf,squirrel,deer,rabbit,hamster,terrestrial animal,mammal,safari,zoo,leopard,cheetah,kangaroo,panda,hippo,rhinoceros,camel,gorilla"),
        c("farm", "\uD83D\uDC04", "Farm animal", Mode.PHOTO, "natural", 2f, Preset(ev = 0f, af = 0, note = "Continuous AF at 2x. Focus on the face."),
            "horse,cow,cattle,sheep,goat,livestock,farm,donkey,bull,pig,lamb,foal,stable,pasture,herd"),
        c("fish", "\uD83D\uDC20", "Fish and aquarium", Mode.PHOTO, "authentic", 1f, Preset(ev = 0.3f, af = 1, note = "EV +0.3. Press the lens to the glass to cut reflections."),
            "fish,aquarium,goldfish,shark,dolphin,whale,jellyfish,coral reef,marine biology,underwater,aquatic,seafood,turtle,sea turtle,octopus,crab,lobster,shrimp,fishing"),
        c("insect", "\uD83E\uDD8B", "Insect", Mode.SUPER_MACRO, null, 0.5f, Preset(af = 1, ev = 0f, note = "Super Macro, single AF. Approach slowly and tap the eye."),
            "insect,butterfly,bee,spider,ant,beetle,dragonfly,ladybug,moth,fly,wasp,grasshopper,caterpillar,arthropod,pollinator,invertebrate,snail,worm,mosquito,bug"),
        c("reptile", "\uD83E\uDD8E", "Reptile or frog", Mode.PHOTO, null, 2f, Preset(af = 1, note = "Single AF at 2x. Stay still and focus on the eye."),
            "snake,lizard,frog,crocodile,reptile,amphibian,gecko,chameleon,iguana,toad,alligator"),
        // ---------------- plants
        c("flower", "\uD83C\uDF38", "Flower", Mode.SUPER_MACRO, null, 0.5f, Preset(ev = 0f, af = 1, note = "Super Macro, single AF. Tap the petal edge; wait for still air."),
            "flower,petal,rose,tulip,daisy,sunflower,lily,orchid,blossom,bouquet,flowering plant,lavender,bud,pollen,cherry blossom,jasmine,lotus,hibiscus,poppy,dandelion,wildflower,floristry,floral design,carnation,peony"),
        c("plant", "\uD83C\uDF3F", "Plant", Mode.PHOTO, "natural", 1f, Preset(ev = 0f, hdr = Tri.AUTO, af = 1, note = "Single AF. Diffused light gives the truest greens."),
            "plant,leaf,houseplant,succulent,cactus,moss,fern,herb,flowerpot,potted plant,seedling,vegetation,garden,gardening,grass,lawn,shrub,bush,foliage,botany,ivy,bamboo,palm tree,palm"),
        c("forest", "\uD83C\uDF32", "Trees and forest", Mode.PHOTO, "natural", 1f, Preset(ev = -0.3f, hdr = Tri.ON, af = 1, note = "EV -0.3 and HDR hold bright sky gaps and shaded trunks."),
            "tree,forest,woodland,jungle,park,rainforest,pine,trunk,branch,woods,grove,orchard,vineyard,nature reserve,autumn,deciduous,evergreen,conifer,redwood,national park,trail,path,hiking,field,meadow,farmland,agriculture,crop"),
        // ---------------- sky and light
        c("bluesky", "\u2601\uFE0F", "Blue sky", Mode.PHOTO, "authentic", 1f, Preset(ev = -0.3f, hdr = Tri.ON, note = "EV -0.3 and HDR keep the blue deep and detail in clouds."),
            "sky,blue,daytime,atmosphere,azure,horizon,atmospheric phenomenon,clear sky,cloudless"),
        c("clouds", "\u26C5", "Clouds", Mode.PHOTO, "authentic", 1f, Preset(ev = -0.7f, hdr = Tri.ON, note = "EV -0.7 and HDR protect bright cloud texture."),
            "cloud,cumulus,cloudscape,overcast,cumulonimbus,stratus,cirrus,cloudy"),
        c("sunset", "\uD83C\uDF05", "Sunrise / sunset", Mode.PHOTO, "warm_sunset", 1f, Preset(ev = -0.7f, hdr = Tri.ON, wb = 4, note = "EV -0.7, HDR and cloudy white balance keep the golden glow."),
            "sunset,sunrise,dusk,dawn,afterglow,twilight,red sky at morning,golden hour,evening,morning,sunbeam,sun rays"),
        c("sun", "\u2600\uFE0F", "Sun", Mode.PHOTO, null, 1f, Preset(ev = -1.3f, hdr = Tri.OFF, note = "EV -1.3 stops the sun blowing out. Never look at it through the screen for long."),
            "sun,sunlight,sunshine,lens flare,sun flare,solar,sunny"),
        c("rainbow", "\uD83C\uDF08", "Rainbow", Mode.PHOTO, "authentic", 1f, Preset(ev = -0.3f, hdr = Tri.ON, note = "EV -0.3 and HDR keep the colours saturated."),
            "rainbow,arc,spectrum,prism"),
        c("moon", "\uD83C\uDF19", "Moon", Mode.NIGHT, null, 6f, Preset(ev = -2f, hdr = Tri.OFF, af = 0, note = "6x and EV -2 keep lunar detail. Brace the phone on something solid."),
            "moon,full moon,crescent,lunar,celestial event,eclipse,supermoon,lunar eclipse"),
        c("stars", "\u2728", "Stars and night sky", Mode.NIGHT, null, 1f, Preset(hdr = Tri.OFF, af = 2, note = "Night exposure with infinity focus. Use a tripod or lean on a wall."),
            "star,stars,night sky,galaxy,milky way,constellation,astronomy,universe,space,aurora,comet,meteor,nebula,astronomical object,starry night,planet"),
        c("fireworks", "\uD83C\uDF86", "Fireworks", Mode.PHOTO, null, 1f, Preset(ev = -1f, hdr = Tri.OFF, af = 2, note = "EV -1 and infinity focus. Brace the phone and shoot a burst."),
            "fireworks,firework,pyrotechnics,sparkler,explosion,celebration,new year,festival lights"),
        c("stage", "\uD83C\uDFA4", "Stage performance", Mode.STAGE, null, 3f, Preset(ev = -1f, hdr = Tri.OFF, af = 0, note = "Stage mode: 3x, EV -1 to protect spotlights, continuous AF."),
            "stage,concert,performance,performing arts,musician,singer,microphone,guitar,drum,band,dj,theatre,theater,show,spotlight,entertainment,music,orchestra,pianist,dancer,dance,ballet,live,lighting,nightclub,disco,karaoke,festival,crowd,audience"),
        c("night", "\uD83C\uDF03", "Night scene", Mode.NIGHT, null, 1f, Preset(hdr = Tri.AUTO, note = "Night exposure. Hold still until the shot finishes."),
            "night,midnight,darkness,nightlife,neon,city lights,street light,lantern,candle,lamp,illumination,light,glow,bonfire,campfire,dark,christmas lights,fairy lights,light painting,evening,lights"),
        // ---------------- water and landscapes
        c("sea", "\uD83C\uDF0A", "Sea", Mode.PHOTO, "authentic", 1f, Preset(ev = 0.3f, hdr = Tri.ON, note = "EV +0.3 and HDR for bright water. Level the horizon."),
            "sea,ocean,coast,wave,wind wave,bay,surf,lagoon,reef,fjord,seascape,shore,seaside,tide,harbor,port,marina,sailing"),
        c("beach", "\uD83C\uDFD6\uFE0F", "Beach", Mode.PHOTO, "authentic", 1f, Preset(ev = 0.7f, hdr = Tri.ON, note = "EV +0.7 stops bright sand turning grey. HDR for the sky."),
            "beach,sand,sandy,seashore,tropical,island,palm beach,dune,shoreline,resort,vacation,holiday,summer,swimsuit"),
        c("lake", "\uD83C\uDFDE\uFE0F", "Lake and river", Mode.PHOTO, "natural", 1f, Preset(ev = -0.3f, hdr = Tri.ON, note = "EV -0.3 and HDR. Shoot low for reflections."),
            "lake,river,pond,stream,creek,water,reflection,canal,waterway,wetland,marsh,swamp,riverbank,reservoir,dam,watercourse,body of water"),
        c("waterfall", "\uD83D\uDCA7", "Waterfall", Mode.PHOTO, "natural", 1f, Preset(ev = -0.3f, hdr = Tri.ON, note = "EV -0.3 and HDR keep white water detail. Brace the phone."),
            "waterfall,cascade,rapids,fountain,spring,geyser,water feature,splash"),
        c("mountain", "\u26F0\uFE0F", "Mountains", Mode.PHOTO, "authentic", 1f, Preset(ev = -0.3f, hdr = Tri.ON, af = 1, note = "EV -0.3, HDR, single AF. Keep the horizon level."),
            "mountain,mountainous landforms,hill,valley,cliff,canyon,rock,peak,highland,plateau,ridge,slope,terrain,landscape,natural landscape,wilderness,cave,geology,alps,summit,volcano,crag,massif,badlands"),
        c("snow", "\u2744\uFE0F", "Snow", Mode.PHOTO, null, 1f, Preset(ev = 1f, hdr = Tri.ON, note = "EV +1 keeps snow white instead of grey. HDR for shadows."),
            "snow,glacier,ice,winter,frost,frozen,blizzard,snowman,ski,snowboard,skiing,icicle,snowflake,arctic,polar"),
        c("desert", "\uD83C\uDFDC\uFE0F", "Desert", Mode.PHOTO, "golden_autumn", 1f, Preset(ev = 0.3f, hdr = Tri.ON, note = "EV +0.3 and HDR. Low sun gives the best dune shapes."),
            "desert,arid,sahara,erg,aeolian landform,badland,savanna,steppe,dry"),
        c("fog", "\uD83C\uDF2B\uFE0F", "Fog or mist", Mode.PHOTO, "natural", 1f, Preset(ev = 0.7f, hdr = Tri.AUTO, note = "EV +0.7 stops fog looking grey and dull."),
            "fog,mist,haze,smog,foggy,misty,dew"),
        c("rain", "\uD83C\uDF27\uFE0F", "Rain or storm", Mode.PHOTO, "natural", 1f, Preset(ev = 0f, hdr = Tri.AUTO, note = "Keep the lens dry. Look for reflections on wet ground."),
            "rain,raindrop,storm,thunderstorm,lightning,umbrella,puddle,wet,drizzle,weather,flood,tornado"),
        // ---------------- built world
        c("building", "\uD83C\uDFE2", "Building", Mode.PHOTO, "authentic", 1f, Preset(ev = -0.3f, hdr = Tri.ON, af = 1, note = "EV -0.3, HDR, single AF. Keep the level green so vertical lines stay straight."),
            "building,architecture,facade,skyscraper,tower,house,home,apartment,residential,office building,condominium,mixed-use,commercial building,real estate,roof,window,door,balcony,wall,brick,tower block,cityscape,downtown,urban design,metropolitan area,construction,structure"),
        c("skyline", "\uD83C\uDFD9\uFE0F", "City skyline", Mode.PHOTO, "authentic", 1f, Preset(ev = -0.3f, hdr = Tri.ON, note = "EV -0.3 and HDR. Use the 0.5x lens for tall buildings."),
            "skyline,city,metropolis,urban area,skyscrapers,downtown area,landmark,tourist attraction,sightseeing,tourism,travel"),
        c("landmark", "\uD83D\uDD4C", "Monument or place of worship", Mode.PHOTO, "authentic", 1f, Preset(ev = -0.3f, hdr = Tri.ON, af = 1, note = "EV -0.3 and HDR. Keep it level; step back and use 1x."),
            "mosque,church,cathedral,temple,shrine,minaret,dome,monastery,palace,castle,fort,monument,statue,historic site,ancient history,ruins,pagoda,synagogue,arch,column,obelisk,memorial,sculpture,historic"),
        c("bridge", "\uD83C\uDF09", "Bridge", Mode.PHOTO, "authentic", 1f, Preset(ev = -0.3f, hdr = Tri.ON, note = "EV -0.3 and HDR. Keep the level on and the bridge centred."),
            "bridge,suspension bridge,viaduct,overpass,arch bridge,footbridge,tunnel,pier,dock"),
        c("interior", "\uD83D\uDECB\uFE0F", "Interior", Mode.PHOTO, "natural", 1f, Preset(ev = 0.3f, hdr = Tri.AUTO, note = "EV +0.3 and auto HDR. Use 0.5x for small rooms and keep lines vertical."),
            "room,interior design,living room,bedroom,kitchen,furniture,couch,table,chair,ceiling,floor,lobby,hall,hotel,restaurant,cafe,shop,store,shopping,mall,office,bathroom,sofa,lamp,curtain,bed,library,museum,gallery,classroom,hospital,gym"),
        c("street", "\uD83D\uDEE3\uFE0F", "Street", Mode.PHOTO, null, 1f, Preset(af = 0, hdr = Tri.AUTO, note = "Continuous AF and auto HDR for quick street shots."),
            "street,road,sidewalk,pavement,alley,crosswalk,asphalt,road surface,urban,market,bazaar,souk,pedestrian,crowd,town,village,neighbourhood,downtown"),
        c("traffic", "\uD83D\uDEA6", "Traffic", Mode.PHOTO, null, 1f, Preset(af = 0, hdr = Tri.OFF, note = "Continuous AF, HDR off so moving cars do not ghost."),
            "traffic,highway,intersection,traffic light,traffic sign,roundabout,parking,parking lot,gas station,lane,road trip,freeway,junction,roadway"),
        // ---------------- vehicles
        c("car", "\uD83D\uDE97", "Car", Mode.PHOTO, "authentic", 1f, Preset(af = 0, hdr = Tri.OFF, note = "Continuous AF, HDR off. Hold the shutter for a burst on moving cars."),
            "car,vehicle,automobile,sports car,suv,van,truck,pickup truck,land vehicle,motor vehicle,windshield,bumper,hood,headlight,license plate,race car,jeep,taxi,luxury vehicle,sedan,coupe,convertible,wheel,tire,rim,automotive design,automotive exterior,supercar,vehicle door"),
        c("bike", "\uD83C\uDFCD\uFE0F", "Motorbike or bicycle", Mode.PHOTO, null, 1f, Preset(af = 0, hdr = Tri.OFF, note = "Continuous AF, burst for moving riders."),
            "motorcycle,bicycle,bike,scooter,cycling,moped,handlebar,mountain bike,road bicycle,cyclist,motorcyclist"),
        c("transport", "\u2708\uFE0F", "Train, plane or boat", Mode.PHOTO, null, 2f, Preset(af = 0, hdr = Tri.OFF, note = "Continuous AF at 2x. Burst for moving transport."),
            "train,tram,airplane,aircraft,helicopter,jet,ship,boat,yacht,sailboat,ferry,bus,locomotive,railway,airport,runway,subway,metro,cruise ship,watercraft,aviation,airliner,spacecraft,rocket,container ship"),
        // ---------------- people
        c("people", "\uD83D\uDE42", "Person", Mode.PORTRAIT, null, 3f, Preset(ev = 0.3f, af = 0, note = "3x is about 72 mm, the classic portrait length. EV +0.3 for skin."),
            "face,person,smile,selfie,portrait,man,woman,boy,girl,head,hair,skin,eyebrow,eyelash,lip,beard,moustache,glasses,sunglasses,hat,cap,turban,forehead,chin,cheek,facial expression,human,fashion,hijab,nose,eye,ear,neck,shoulder,jaw,hairstyle,model,cool,gesture,youth,adult,lady,gentleman,cheeks"),
        c("group", "\uD83D\uDC65", "Group photo", Mode.PHOTO, null, 1f, Preset(hdr = Tri.AUTO, af = 1, note = "1x so everyone fits. Tap a face to focus; take two shots in case of blinks."),
            "team,party,family,group,social group,community,event,gathering,friendship,sports team,class,students,people,fun,leisure,crew,ceremony,meeting,conference,audience,graduation,picnic,friends,vacation"),
        c("child", "\uD83D\uDC76", "Baby or child", Mode.PHOTO, "natural", 2f, Preset(ev = 0.3f, af = 0, hdr = Tri.OFF, note = "Continuous AF, EV +0.3, no flash. Shoot at eye level and use a burst."),
            "baby,child,toddler,infant,kid,childhood,newborn,playground,toy,teddy bear,doll,school,kindergarten,stroller,pacifier,playing"),
        c("wedding", "\uD83D\uDC8D", "Wedding", Mode.PHOTO, "natural", 2f, Preset(ev = 0.3f, hdr = Tri.AUTO, af = 0, note = "EV +0.3 keeps the white dress detailed. Continuous AF at 2x."),
            "wedding,bride,groom,wedding dress,bridal,engagement,marriage,veil,bouquet toss,wedding ceremony,gown,tuxedo,suit"),
        c("sport", "\u26BD", "Sport", Mode.PHOTO, null, 3f, Preset(af = 0, hdr = Tri.OFF, note = "Continuous AF at 3x, HDR off, burst for action."),
            "sport,sports,football,soccer,basketball,tennis,golf,running,swimming,marathon,athlete,stadium,race,gym,yoga,cricket,baseball,volleyball,player,competition,ball,match,training,exercise,fitness,skateboard,surfing,boxing,martial arts,horse riding,hockey,rugby"),
        // ---------------- close things
        c("text", "\uD83D\uDCC4", "Text or document", Mode.SCAN_DOCUMENT, null, 1f, Preset(ev = 0.7f, af = 1, note = "Scan Document: EV +0.7 turns grey paper white. Hold square on to the page."),
            "text,font,document,paper,handwriting,receipt,page,book,newspaper,magazine,letter,poster,menu,invoice,form,certificate,whiteboard,blackboard,notebook,paperwork,calligraphy,pamphlet,brochure,label,sign,signage,envelope,card,ticket,map,diagram,printing,publication,paper product,bookcase,writing,signature,number,logo,banner,quran,mushaf"),
        c("screen", "\uD83D\uDDA5\uFE0F", "Screen", Mode.PHOTO, null, 1f, Preset(ev = -0.7f, hdr = Tri.OFF, af = 1, note = "EV -0.7 stops the screen washing out. Stay parallel and tap the text to focus."),
            "computer monitor,display device,laptop,television,tablet computer,screen,monitor,computer,desktop computer,mobile phone,smartphone,electronic device,gadget,display,led-backlit lcd display,flat panel display,output device,netbook,personal computer,computer keyboard,technology,electronics,multimedia,software,website,user interface"),
        c("art", "\uD83C\uDFA8", "Art or painting", Mode.PHOTO, "natural", 1f, Preset(ev = 0f, af = 1, note = "Single AF. Stay parallel to the work and avoid glare."),
            "painting,art,drawing,mural,graffiti,sketch,illustration,artwork,visual arts,modern art,canvas,poster art,cartoon,pottery,ceramic,craft,handicraft,mosaic,tapestry,calligraphy art,sculpture art"),
        c("macro", "\uD83D\uDD0E", "Close-up", Mode.SUPER_MACRO, null, 0.5f, Preset(af = 1, note = "Super Macro, single AF. Stay 2 to 5 cm away and tap to focus."),
            "macro photography,close-up,texture,pattern,droplet,dew,jewellery,jewelry,coin,ring,watch,gemstone,diamond,button,screw,circuit,electronics chip,needle,thread,fabric,eye macro,necklace,earrings,bracelet,crystal,mineral,seed,wood grain,metal,detail,nail,key,pen,pencil"),
        c("fire", "\uD83D\uDD25", "Fire or candle", Mode.PHOTO, null, 1f, Preset(ev = -1f, hdr = Tri.OFF, note = "EV -1 keeps flame colour instead of a white blob."),
            "fire,flame,candle,campfire,fireplace,burning,torch,heat,ember,lighter,barbecue grill,bonfire fire"),
        c("toy", "\uD83E\uDDF8", "Toys and collectibles", Mode.PHOTO, "authentic", 1f, Preset(ev = 0.3f, af = 1, note = "EV +0.3, single AF. Soft window light gives clean colour."),
            "lego,figurine,action figure,toy,collectible,model car,miniature,plush,stuffed toy,board game,puzzle,game,video game,console"),
        c("product", "\uD83D\uDCF7", "Product shot", Mode.PHOTO, "authentic", 2f, Preset(ev = 0.3f, af = 1, note = "2x lens, EV +0.3, single AF. Use window light and a plain background."),
            "product,shoe,footwear,bag,handbag,clothing,dress,shirt,jacket,cosmetics,perfume,bottle product,packaging,box,gift,gift wrap,accessory,sneaker,sunglasses product,headphones,camera,lens,speaker,appliance,tool,furniture product,luggage")
    )

    private val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
    private val history = ArrayDeque<String?>()
    @Volatile private var busy = false

    /** How many different subjects the engine knows, for the About screen. */
    val labelCount: Int get() = cats.sumOf { it.words.size }
    val sceneCount: Int get() = cats.size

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
                    val cat = cats.firstOrNull { t in it.words } ?: continue
                    best = cat; bestConf = l.confidence
                }
                busy = false
                // a scene counts only when it wins in at least 2 of the last 3 frames
                history.addLast(best?.key)
                if (history.size > 3) history.removeFirst()
                val stable = history.filterNotNull().groupingBy { it }.eachCount()
                    .filter { it.value >= 2 }.maxByOrNull { it.value }?.key
                val cat = cats.firstOrNull { it.key == stable }
                cb(cat?.let { Suggestion(it.key, it.icon, it.title, it.mode, it.filter, it.zoom, it.preset) })
            }
            .addOnFailureListener { busy = false; cb(null) }
    }

    fun close() = labeler.close()
}
