# Treat Town: Play Store checklist

Everything needed to go from this repository to a published app. Work through it top to
bottom. Items marked **(you)** need your accounts or decisions; nothing secret ever goes
into git.

---

## 1. One-time setup (you)

### 1.1 Upload key (signing)

Play App Signing holds the real app signing key; you sign uploads with an **upload key**.

```
keytool -genkeypair -v -keystore treattown-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Keep the `.jks` file **outside** the repository (or in it, if you must: `*.jks` is git-ignored)
and back it up together with its passwords (password manager). Then add to
`local.properties` (git-ignored):

```
release.storeFile=../keys/treattown-upload.jks
release.storePassword=...
release.keyAlias=upload
release.keyPassword=...
```

`release.storeFile` is relative to the project folder. Without these lines, release builds
are unsigned (fine for testing R8, not for Play).

### 1.2 Production IDs and keys

Also in `local.properties` (see docs/NOTES.md, M8, for where each one comes from):

```
admob.appId=ca-app-pub-...~...
admob.rewardedId=ca-app-pub-.../...
admob.interstitialId=ca-app-pub-.../...
play.licenseKey=MIIBIjANBgkq...
```

A **signed** release build refuses to build without the three AdMob IDs, so test ads can
never reach production by accident.

### 1.3 Firebase

Put `google-services.json` in `app/` (git-ignored). Analytics, Crashlytics and Remote
Config switch on by themselves.

### 1.4 Public links

In `gradle.properties`: `treattown.privacyPolicyUrl` (your hosted privacy policy, see §5)
and `treattown.supportEmail`. These are shown in Settings.

---

## 2. Build the release

```
./gradlew clean test bundleRelease
```

- Output: `app/build/outputs/bundle/release/app-release.aab` (about 7 MB; the limit is 150 MB
  and our budget is 60 MB).
- Raise `versionCode` in `app/build.gradle.kts` by 1 for every upload; set `versionName`
  to what players should see.
- R8 shrinking and resource shrinking are on. The Baseline Profile in
  `app/src/release/generated/baselineProfiles/` is compiled in automatically. After big UI
  changes, regenerate it with an English-language emulator running:
  `./gradlew :app:generateReleaseBaselineProfile`.
- 16 KB page sizes: the only native code is two tiny AndroidX libraries that are built with
  16 KB alignment, and the bundle stores them uncompressed and page-aligned (checked in M9;
  see docs/NOTES.md for how to re-check).
- Crashlytics de-obfuscation: the R8 mapping file is uploaded automatically when Firebase is
  configured. Play Console also takes it from the bundle.

---

## 3. Play Console: create the app (you)

1. **Create app**: name **Treat Town: Match 3 Puzzle**, default language English (United
   States), **Game**, **Free**. Accept the declarations.
2. **Store settings**: category **Puzzle**; tags e.g. Match 3, Casual, Puzzle; contact email
   = your support email; website optional.
3. **Monetize > Products > In-app products**: create the 11 products from docs/NOTES.md
   (M8) with exactly those IDs, then activate them.
4. **Monetize > Monetization setup**: copy the licence key into `play.licenseKey` (§1.2).

---

## 4. App content (Policy > App content) (you)

### 4.1 Privacy policy
The URL of your hosted copy of `docs/PRIVACY_POLICY.md` (§5).

### 4.2 Ads
**Yes, my app contains ads.**

### 4.3 App access
**All functionality is available without special access** (no login).

### 4.4 Content rating (IARC questionnaire)
- Category: **Game** (puzzle).
- Violence, fear, sexuality, crude humour, language, drugs/alcohol/tobacco: **No**.
- Gambling or simulated gambling: **No**. (No casino mechanics, no randomised paid
  rewards: every item shows exactly what it contains.)
- Users interact or exchange content: **No** (no chat, no user content).
- Shares the user's current physical location with other users: **No**.
- Allows purchases of digital goods: **Yes**. Contains ads: **Yes**.
- Expected result: Everyone / PEGI 3 / USK 0 (with "In-app purchases" notices).

### 4.5 Target audience and content
- Target age groups: **13–15, 16–17, 18 and over**. Do **not** select any under-13 group.
- "Could your store listing unintentionally appeal to children?" **No**: the listing is
  written for teens and adults, and the app does not take part in Designed for Families.
- Ads in the app are limited to teen-rated (T) content in code.

### 4.6 Advertising ID
**Yes**, the app uses the advertising ID (Google Mobile Ads, Firebase Analytics) for
**Advertising or marketing** and **Analytics**. The `AD_ID` permission comes from the Ads SDK.

### 4.7 Other declarations
News app: No. COVID-19: No. Government app: No. Financial features: None. Health: No.
Data deletion: see 4.8. Foreground services: none. Photo/video permissions: none.

### 4.8 Data safety
Based on the SDKs in this build: Google Mobile Ads + UMP, Firebase Analytics, Firebase
Crashlytics, Firebase Remote Config, Google Play Billing, Play Review/Updates. Game progress,
settings and purchase records stay **on the device** (DataStore; Android backup may copy
them to the player's own Google Drive backup, which Google handles).

- Does your app collect or share any of the required user data types? **Yes.**
- Is all user data encrypted in transit? **Yes** (all SDK traffic is HTTPS).
- Do you provide a way for users to request that their data be deleted? **Yes**: by email
  to your support address (you can delete a Firebase Analytics app-instance's data in the
  Firebase console). Game data is deleted by uninstalling or clearing app data.

| Data type | Collected | Shared | Optional? | Purposes | Comes from |
|---|---|---|---|---|---|
| Location: Approximate location | Yes | Yes | No (required) | Advertising or marketing; Fraud prevention, security and compliance; Analytics | Google Mobile Ads (IP-based) |
| App activity: App interactions | Yes | Yes | No | Analytics; Advertising or marketing | Firebase Analytics, Google Mobile Ads |
| App info and performance: Crash logs | Yes | No | No | App functionality; Analytics | Crashlytics, Google Mobile Ads |
| App info and performance: Diagnostics | Yes | Yes | No | App functionality; Analytics; Advertising (ads SDK) | Crashlytics, Google Mobile Ads, Firebase |
| App info and performance: Other app performance data | Yes | Yes | No | Analytics; Advertising or marketing | Google Mobile Ads |
| Device or other IDs | Yes | Yes | No | Advertising or marketing; Analytics; Fraud prevention, security and compliance | Google Mobile Ads (advertising ID), Firebase installation ID, Crashlytics |
| Financial info: Purchase history | Yes | No | No | Analytics | `iap_purchase` analytics event (product ID and price only; payments are handled by Google Play) |

Not collected: name, email, contacts, precise location, messages, photos, audio, files,
calendar, health, web history, user-generated content.
"Data is processed ephemerally": No. Shared data is shared with Google (ads) as a service
provider and ad network.

Always cross-check against Google's current SDK disclosures before submitting:
- Google Mobile Ads: developers.google.com/admob/android/privacy/play-data-disclosure
- Firebase: firebase.google.com/docs/android/play-data-disclosure

---

## 5. Privacy policy

`docs/PRIVACY_POLICY.md` is a template matching §4.8. Fill in the bracketed parts, have it
checked if you are unsure about your local law, and host it at a public URL (GitHub Pages,
Google Sites or your own site). Put that URL in Play Console (§4.1) and in
`gradle.properties` (`treattown.privacyPolicyUrl`).

---

## 6. Store listing

**Title (30 max):** Treat Town: Match 3 Puzzle (26 characters).

Add each translation in Play Console > Grow > Store presence > Main store listing >
Manage translations: Spanish (es-419 and/or es-ES), Portuguese (pt-BR), Hindi (hi-IN),
Indonesian (id), Russian (ru-RU), German (de-DE), French (fr-FR), Turkish (tr-TR). The title
stays "Treat Town: Match 3 Puzzle" in every language.

### 6.1 Short description (80 max)

| Language | Short description | Length |
|---|---|---|
| English | Match sweet treats, restore a cosy town and enjoy 120 relaxing puzzle levels! | 77 |
| Spanish | ¡Combina dulces, restaura un pueblo acogedor y disfruta de 120 niveles! | 71 |
| Portuguese (BR) | Combine doces, restaure uma cidade aconchegante e curta 120 níveis! | 67 |
| Hindi | मिठाइयाँ मिलाएँ, प्यारा शहर सजाएँ और 120 मज़ेदार पहेली लेवल खेलें! | 66 |
| Indonesian | Cocokkan kue manis, pulihkan kota yang nyaman, dan nikmati 120 level! | 69 |
| Russian | Собирайте сладости, восстанавливайте уютный город и проходите 120 уровней! | 74 |
| German | Kombiniere Leckereien, baue eine gemütliche Stadt auf: 120 entspannte Level! | 76 |
| French | Associez des douceurs, restaurez une ville douillette : 120 niveaux relaxants ! | 79 |
| Turkish | Tatlıları eşleştir, şirin bir kasabayı yenile ve 120 bölümün tadını çıkar! | 74 |

### 6.2 Full description (4000 max)

**English**

> Welcome to Treat Town, where every sweet match brings a sleepy little town back to life!
>
> Grandma has left Lily her whole town, but it is all crumbs and dust. Swap cupcakes,
> donuts, macarons, cookies, cherries and blueberry muffins to make matches of three or
> more, earn stars and use them to restore Bakery Street and Chocolate Harbor, one cosy
> task at a time.
>
> SWEET PUZZLES
> • 120 hand-tuned levels that start gentle and grow into real brain teasers
> • Make Rockets, Bombs, Kites and Rainbow Swirls, then swap two together for huge combos
> • Crates, chains, frosting, syrup, cookie jars and gift boxes keep every level fresh
> • Hammer, Hand Swap and Shuffle boosters for tricky moments
>
> A TOWN TO CALL HOME
> • Restore 24 places with your stars and follow Lily's story
> • Daily gifts, three daily quests and a weekly chest
> • Seasonal events with their own rewards
> • A piggy bank that fills up as you win
>
> PLAY YOUR WAY
> • Plays fully offline: no account, no login
> • Colour-blind mode with a symbol on every treat, plus a reduce-motion option
> • Available in English, Español, Português, हिन्दी, Bahasa Indonesia, Русский, Deutsch,
>   Français and Türkçe
>
> Treat Town is free to play. It contains ads and optional in-app purchases. Every shop item
> shows exactly what you get: there are no random paid rewards. You can remove ads between
> levels with a single purchase.

**Spanish**

> ¡Bienvenido a Treat Town, donde cada combinación dulce devuelve la vida a un pueblito dormido!
>
> La abuela le dejó a Lily todo su pueblo, pero solo quedan migas y polvo. Intercambia
> cupcakes, donas, macarons, galletas, cerezas y magdalenas de arándanos para hacer
> combinaciones de tres o más, gana estrellas y úsalas para restaurar la Calle Panadería y el
> Puerto Chocolate, tarea a tarea.
>
> PUZLES DULCES
> • 120 niveles ajustados a mano que empiezan suaves y se vuelven auténticos retos
> • Crea cohetes, bombas, cometas y remolinos arcoíris, y combina dos para efectos enormes
> • Cajas, cadenas, glaseado, sirope, tarros de galletas y cajas de regalo en cada nivel
> • Potenciadores Martillo, Cambio libre y Mezclar para los momentos difíciles
>
> UN PUEBLO PARA TI
> • Restaura 24 lugares con tus estrellas y sigue la historia de Lily
> • Regalos diarios, tres misiones al día y un cofre semanal
> • Eventos de temporada con recompensas propias
> • Una alcancía que se llena con cada victoria
>
> JUEGA A TU MANERA
> • Funciona sin conexión: sin cuenta ni registro
> • Modo para daltónicos con un símbolo en cada dulce y opción de reducir movimiento
> • Disponible en 9 idiomas
>
> Treat Town es gratis. Incluye anuncios y compras opcionales dentro de la app. Cada artículo de
> la tienda muestra exactamente lo que recibes: no hay recompensas aleatorias de pago. Puedes
> quitar los anuncios entre niveles con una sola compra.

**Portuguese (BR)**

> Bem-vindo a Treat Town, onde cada combinação doce traz uma cidadezinha de volta à vida!
>
> A vovó deixou para Lily a cidade inteira, mas só restaram migalhas e poeira. Troque cupcakes,
> donuts, macarons, cookies, cerejas e muffins de mirtilo para formar combinações de três ou
> mais, ganhe estrelas e use-as para restaurar a Rua da Padaria e o Porto do Chocolate, uma
> tarefa de cada vez.
>
> QUEBRA-CABEÇAS DOCES
> • 120 níveis ajustados à mão, do mais tranquilo ao verdadeiro desafio
> • Crie foguetes, bombas, pipas e redemoinhos arco-íris e junte dois para combos enormes
> • Caixotes, correntes, cobertura, calda, potes de cookies e caixas de presente
> • Reforços Martelo, Troca livre e Embaralhar para as horas difíceis
>
> UMA CIDADE PARA CHAMAR DE SUA
> • Restaure 24 lugares com suas estrelas e acompanhe a história da Lily
> • Presentes diários, três missões por dia e um baú semanal
> • Eventos sazonais com recompensas próprias
> • Um cofrinho que enche a cada vitória
>
> JOGUE DO SEU JEITO
> • Funciona offline: sem conta, sem login
> • Modo daltônico com um símbolo em cada doce e opção de reduzir movimento
> • Disponível em 9 idiomas
>
> Treat Town é gratuito. Contém anúncios e compras opcionais no app. Cada item da loja mostra
> exatamente o que você recebe: não há recompensas aleatórias pagas. Você pode remover os
> anúncios entre níveis com uma única compra.

**Hindi**

> Treat Town में आपका स्वागत है, जहाँ हर मीठा मैच एक सोए हुए छोटे शहर में फिर से जान डाल देता है!
>
> दादी ने लिली को अपना पूरा शहर दे दिया है, पर वहाँ बस टुकड़े और धूल है। कपकेक, डोनट, मैकरॉन,
> कुकी, चेरी और ब्लूबेरी मफ़िन की अदला-बदली करके तीन या ज़्यादा का मैच बनाएँ, स्टार कमाएँ और
> उनसे बेकरी स्ट्रीट और चॉकलेट हार्बर को एक-एक काम करके फिर से सजाएँ।
>
> मीठी पहेलियाँ
> • 120 ध्यान से बनाए गए लेवल, आसान शुरुआत से असली चुनौती तक
> • रॉकेट, बम, पतंग और रेनबो स्वर्ल बनाएँ, और दो को मिलाकर बड़े कॉम्बो पाएँ
> • क्रेट, ज़ंजीरें, फ़्रॉस्टिंग, सिरप, कुकी जार और गिफ़्ट बॉक्स हर लेवल को नया बनाते हैं
> • मुश्किल पलों के लिए हथौड़ा, हैंड स्वैप और शफ़ल बूस्टर
>
> अपना प्यारा शहर
> • अपने स्टार से 24 जगहें सजाएँ और लिली की कहानी देखें
> • रोज़ का गिफ़्ट, रोज़ तीन क्वेस्ट और हफ़्ते का संदूक
> • मौसमी इवेंट और उनके अपने इनाम
> • हर जीत के साथ भरती गुल्लक
>
> अपने तरीके से खेलें
> • पूरी तरह ऑफ़लाइन: कोई अकाउंट या लॉगिन नहीं
> • कलर-ब्लाइंड मोड (हर मिठाई पर निशान) और मूवमेंट कम करने का विकल्प
> • 9 भाषाओं में उपलब्ध
>
> Treat Town मुफ़्त है। इसमें विज्ञापन और वैकल्पिक इन-ऐप खरीदारी हैं। दुकान की हर चीज़ में साफ़
> लिखा है कि आपको क्या मिलेगा: कोई रैंडम पेड इनाम नहीं। एक खरीदारी से लेवल के बीच के
> विज्ञापन हटा सकते हैं।

**Indonesian**

> Selamat datang di Treat Town, tempat setiap padanan manis menghidupkan kembali kota kecil yang sepi!
>
> Nenek mewariskan seluruh kotanya kepada Lily, tapi isinya hanya remah dan debu. Tukar cupcake,
> donat, macaron, kue kering, ceri, dan muffin blueberry untuk membuat padanan tiga atau lebih,
> kumpulkan bintang, lalu pulihkan Jalan Toko Roti dan Pelabuhan Cokelat satu per satu.
>
> TEKA-TEKI MANIS
> • 120 level yang disetel dengan teliti, dari santai sampai menantang
> • Buat Roket, Bom, Layang-layang, dan Pusaran Pelangi, lalu gabungkan dua untuk kombo besar
> • Peti, rantai, krim, sirup, toples kue, dan kotak hadiah di setiap level
> • Penguat Palu, Tukar Bebas, dan Kocok untuk saat-saat sulit
>
> KOTA UNTUKMU
> • Pulihkan 24 tempat dengan bintangmu dan ikuti kisah Lily
> • Hadiah harian, tiga misi setiap hari, dan peti mingguan
> • Event musiman dengan hadiah khusus
> • Celengan yang terisi setiap kali menang
>
> MAIN SESUKAMU
> • Bisa dimainkan offline sepenuhnya: tanpa akun, tanpa login
> • Mode buta warna dengan simbol di setiap kue dan opsi kurangi gerakan
> • Tersedia dalam 9 bahasa
>
> Treat Town gratis dimainkan. Berisi iklan dan pembelian dalam aplikasi yang opsional. Setiap
> item di toko menunjukkan persis apa yang kamu dapat: tidak ada hadiah acak berbayar. Iklan di
> antara level bisa dihapus dengan sekali beli.

**Russian**

> Добро пожаловать в Treat Town, где каждая сладкая комбинация возвращает к жизни уснувший городок!
>
> Бабушка оставила Лили весь свой город, но там одни крошки и пыль. Меняйте местами капкейки,
> пончики, макаруны, печенье, вишни и черничные маффины, собирайте по три и больше, получайте
> звёзды и восстанавливайте Пекарную улицу и Шоколадную гавань шаг за шагом.
>
> СЛАДКИЕ ГОЛОВОЛОМКИ
> • 120 уровней, настроенных вручную: от спокойных до настоящих испытаний
> • Ракеты, бомбы, воздушные змеи и радужные вихри, а сочетание двух даёт мощные комбо
> • Ящики, цепи, глазурь, сироп, банки с печеньем и подарочные коробки
> • Бустеры «Молоток», «Свободный обмен» и «Перемешать» для трудных моментов
>
> ГОРОД, КОТОРЫЙ СТАНЕТ ДОМОМ
> • Восстановите 24 места за звёзды и следите за историей Лили
> • Ежедневные подарки, три задания в день и сундук недели
> • Сезонные события со своими наградами
> • Копилка, которая наполняется с каждой победой
>
> ИГРАЙТЕ ПО-СВОЕМУ
> • Полностью работает без интернета: без аккаунта и входа
> • Режим для дальтоников с символом на каждой сладости и опция «Меньше движения»
> • 9 языков интерфейса
>
> Treat Town бесплатна. В игре есть реклама и необязательные покупки. Каждый товар в магазине
> точно показывает, что вы получите: никаких случайных платных наград. Рекламу между уровнями
> можно отключить одной покупкой.

**German**

> Willkommen in Treat Town, wo jede süße Kombination ein verschlafenes Städtchen wieder zum Leben erweckt!
>
> Oma hat Lily ihre ganze Stadt vererbt, doch dort gibt es nur Krümel und Staub. Tausche Cupcakes,
> Donuts, Macarons, Kekse, Kirschen und Blaubeermuffins, bilde Reihen aus drei oder mehr, sammle
> Sterne und baue damit die Bäckergasse und den Schokoladenhafen Schritt für Schritt wieder auf.
>
> SÜSSE RÄTSEL
> • 120 handabgestimmte Level, von entspannt bis richtig knifflig
> • Baue Raketen, Bomben, Drachen und Regenbogenwirbel und kombiniere zwei für riesige Effekte
> • Kisten, Ketten, Zuckerguss, Sirup, Keksdosen und Geschenkboxen
> • Booster wie Hammer, Freier Tausch und Mischen für schwierige Momente
>
> EINE STADT ZUM WOHLFÜHLEN
> • Restauriere 24 Orte mit deinen Sternen und erlebe Lilys Geschichte
> • Tagesgeschenke, drei tägliche Aufgaben und eine Wochentruhe
> • Saisonale Events mit eigenen Belohnungen
> • Ein Sparschwein, das sich mit jedem Sieg füllt
>
> SPIEL, WIE DU WILLST
> • Komplett offline spielbar: kein Konto, kein Login
> • Farbenblind-Modus mit Symbol auf jeder Leckerei und Option „Bewegung reduzieren“
> • In 9 Sprachen verfügbar
>
> Treat Town ist kostenlos spielbar. Das Spiel enthält Werbung und optionale In-App-Käufe. Jeder
> Artikel im Shop zeigt genau, was du bekommst: keine zufälligen kostenpflichtigen Belohnungen.
> Werbung zwischen Levels lässt sich mit einem Kauf entfernen.

**French**

> Bienvenue à Treat Town, où chaque association gourmande redonne vie à une petite ville endormie !
>
> Mamie a légué toute sa ville à Lily, mais il n’y reste que des miettes et de la poussière.
> Échangez cupcakes, beignets, macarons, cookies, cerises et muffins aux myrtilles pour aligner
> trois douceurs ou plus, gagnez des étoiles et restaurez la rue de la Boulangerie et Port
> Chocolat, une tâche à la fois.
>
> DES PUZZLES GOURMANDS
> • 120 niveaux réglés à la main, des plus doux aux vrais casse-têtes
> • Créez fusées, bombes, cerfs-volants et tourbillons arc-en-ciel, et associez-en deux pour
>   d’énormes combos
> • Caisses, chaînes, glaçage, sirop, bocaux à cookies et boîtes cadeaux
> • Bonus Marteau, Échange libre et Mélange pour les moments délicats
>
> UNE VILLE OÙ IL FAIT BON VIVRE
> • Restaurez 24 lieux avec vos étoiles et suivez l’histoire de Lily
> • Cadeaux quotidiens, trois quêtes par jour et un coffre hebdomadaire
> • Événements saisonniers avec leurs propres récompenses
> • Une tirelire qui se remplit à chaque victoire
>
> JOUEZ À VOTRE FAÇON
> • Entièrement jouable hors ligne : ni compte ni connexion
> • Mode daltonien avec un symbole sur chaque douceur et option « Réduire les animations »
> • Disponible en 9 langues
>
> Treat Town est gratuit. Il contient des publicités et des achats intégrés facultatifs. Chaque
> article de la boutique indique exactement ce que vous obtenez : aucune récompense payante
> aléatoire. Vous pouvez supprimer les publicités entre les niveaux en un seul achat.

**Turkish**

> Her tatlı eşleşmenin uykudaki küçük bir kasabayı yeniden canlandırdığı Treat Town’a hoş geldin!
>
> Büyükanne bütün kasabasını Lily’ye bıraktı ama her yer kırıntı ve toz içinde. Kek, donut,
> makaron, kurabiye, kiraz ve yaban mersinli muffinlerin yerini değiştirerek üç veya daha fazlasını
> eşleştir, yıldız kazan ve Fırın Sokağı ile Çikolata Limanı’nı adım adım yenile.
>
> TATLI BULMACALAR
> • Sakin başlayıp gerçek bir meydan okumaya dönüşen, özenle ayarlanmış 120 bölüm
> • Roket, Bomba, Uçurtma ve Gökkuşağı Girdabı yap, ikisini birleştirerek dev kombolar yakala
> • Sandıklar, zincirler, krema, şurup, kurabiye kavanozları ve hediye kutuları
> • Zor anlar için Çekiç, Serbest Takas ve Karıştır güçlendiricileri
>
> SENİN KASABAN
> • Yıldızlarınla 24 yeri yenile ve Lily’nin hikâyesini takip et
> • Günlük hediyeler, her gün üç görev ve haftalık sandık
> • Kendi ödülleri olan sezonluk etkinlikler
> • Her galibiyetle dolan bir kumbara
>
> İSTEDİĞİN GİBİ OYNA
> • Tamamen çevrimdışı oynanır: hesap ya da giriş gerekmez
> • Her tatlıda sembol gösteren renk körü modu ve hareketi azaltma seçeneği
> • 9 dilde kullanılabilir
>
> Treat Town ücretsizdir. Reklamlar ve isteğe bağlı uygulama içi satın alımlar içerir. Mağazadaki
> her ürün tam olarak ne alacağını gösterir: rastgele ücretli ödül yoktur. Bölümler arasındaki
> reklamları tek bir satın almayla kaldırabilirsin.

### 6.3 Graphics

- **App icon:** 512 × 512 PNG, exported from the launcher icon (cupcake on pink). Replace
  `app/src/main/res/drawable/ic_launcher_foreground.xml` first if you commission real art.
- **Feature graphic (1024 × 500):** Treat Town's Bakery Street at golden hour, half
  restored (bright awning, lit lamps) and half still grey. Lily in front, waving, a few
  treats (cupcake, donut, macaron) floating in an arc with sparkles. Title text
  "Treat Town" on the left third; keep the centre free of text (Play may overlay a play
  button). No device frames.
- **8 phone screenshots** (1080 × 1920 or 1080 × 2400, portrait), each with a short caption
  band at the top in the listing's language:
  1. A cascade mid-combo with particles and the "Treat-tastic!" callout: *Sweet, satisfying matches*.
  2. Rainbow Swirl + Bomb combo clearing half the board: *Mix specials for huge combos*.
  3. Bakery Street before/after split: *Restore a cosy town with your stars*.
  4. Lily and Grandma's letter dialogue: *Follow Lily's story*.
  5. The level map with HARD and SUPER HARD nodes: *120 hand-tuned levels*.
  6. Daily gift calendar + quests panel: *Daily gifts, quests and a weekly chest*.
  7. Halloween (or current) event panel with its reward track: *Seasonal events*.
  8. Settings with colour-blind symbols visible on the board: *Play your way, offline, in 9 languages*.
  Capture them from a release build on a clean emulator (Pixel 7, English), with the DEV
  overlay absent. Repeat with each language for localised listings if you can.

---

## 7. Testing tracks (you)

### 7.1 Internal testing (first)
1. Testing > Internal testing > Create release, upload the `.aab`, add yourself as tester.
2. Install from the opt-in link and check: purchases (use license testers: Setup >
   License testing), real ads with your AdMob IDs (never click your own ads; add your device
   as an AdMob test device), the consent form in the EEA (or a VPN), notifications, and that
   `remove_ads` restores after reinstalling.

### 7.2 Closed testing (required for new personal developer accounts)
Google requires at least **12 testers opted in for 14 continuous days** before you can apply
for production access.
1. Testing > Closed testing > Create track (e.g. "Alpha"). Upload the same `.aab`.
2. Testers: create an email list with **at least 12** (better 15–20 in case some drop out)
   Google accounts, or use a Google Group.
3. Countries: pick the ones you will launch in.
4. Send the opt-in link. Every tester must **accept** and **install from Play**.
5. Keep them opted in for 14 days in a row. Ship 1–2 updates in that time (raise
   `versionCode`) and ask testers for feedback; Play asks about this when you apply.
6. Dashboard > Apply for production: describe the testing, what you changed from feedback,
   and why the app is ready.

### 7.3 Before production
- Pre-launch report (runs automatically on test tracks): fix crashes and accessibility
  warnings it lists.
- Android vitals: no ANR or crash clusters.
- Production: start with a **staged rollout** (e.g. 20 %), watch Crashlytics for 2–3 days,
  then go to 100 %.

---

## 8. Every update

- [ ] `versionCode` +1, `versionName` updated
- [ ] `./gradlew clean test bundleRelease` is green
- [ ] Banned-word check: the store text and strings must never contain the three words in
      the spec (`StringResourcesTest` checks the app's strings)
- [ ] New strings translated in all 9 languages (`StringResourcesTest` fails otherwise)
- [ ] Data safety still matches the SDK list (§4.8) if dependencies changed
- [ ] Baseline Profile regenerated after big UI changes
