package pk.org.x.stickerport.data.urdu

/**
 * Common Roman Urdu words and their Urdu spelling: one Urdu word per line, then the ways people
 * write it in Latin letters (_ stands for a space within the Urdu). Words not here go through [RomanUrdu]'s spelling rules instead.
 */
internal object RomanUrduWords {

    /** Spellings that are English words too: they convert, but never by themselves make text look like Roman Urdu. */
    val ENGLISH_TOO = setOf(
        "main", "me", "he", "the", "to", "or", "do", "so", "is", "us", "use", "sun", "are", "ha", "han", "na",
        "bas", "mat", "log", "din", "tab", "jo", "kam", "ab", "ho", "aap", "ki", "ka", "ke", "ko", "se", "pe",
        "par", "hum", "bat", "char", "sab", "jab", "agar", "bhai", "dil", "jan", "pyar", "ne", "hi", "bol", "dekh",
        "chal", "mil", "kar", "lo", "de", "ja", "aa", "a", "i", "o", "ek", "sona", "rona", "time", "cricket", "salam"
    )

    const val LIST = """
میں main mein mai
تم tum
آپ aap ap
ہم hum hm
وہ woh wo voh vo
یہ yeh ye yah
ہے hai hay he h
ہیں hain hen hein
تھا tha
تھی thi
تھے thay the thy
ہو ho
ہوں hoon hun hu
کیا kya kia kiya
کیوں kyun kyon kyu kiun
کیسے kaise kese kaisay
کیسا kaisa kesa
کیسی kaisi kesi
کون kaun kon
کب kab
کہاں kahan kahaan
کتنا kitna
کتنی kitni
نہیں nahi nahin nai nhi nahee
ہاں haan han ha
جی ji jee
اور aur or
بھی bhi bi
تو to tou toh
کا ka
کی ki
کے ke
کو ko
سے se say
پر par pr
پہ pe
نے ne
تک tak
لیے liye liay
ساتھ saath sath
بعد baad
پہلے pehle pehlay
اب ab
ابھی abhi
پھر phir fir
کبھی kabhi
ہمیشہ hamesha
آج aaj aj
کل kal
رات raat
دن din
صبح subah
شام shaam sham
یار yaar yar
دوست dost
بھائی bhai bhae
بہن behan
امی ammi ami
ابو abbu abu
بیٹا beta
بیٹی beti
بچہ bacha
بچے bachay bache
لوگ log
سب sab
کوئی koi
کچھ kuch kuchh
بہت bohat bahut bht bohot buhat
زیادہ zyada ziada
کم kam
اچھا acha achha
اچھی achi achhi
اچھے achay ache
برا bura
بری buri
پیارا pyara
پیاری pyari
پیارے pyare pyaray
پیار pyar pyaar
محبت mohabbat muhabbat
دل dil
جان jaan jan
خوش khush
خوشی khushi
غم gham
اداس udaas udas
کمال kamal kamaal
حال haal hal
حالت haalat halat
زبردست zabardast
واہ wah waah
شکریہ shukriya shukria
مہربانی meharbani
معاف maaf
معذرت maazrat
سلام salam salaam
السلام assalam asalam
علیکم alaikum alaykum
خدا khuda
حافظ hafiz
اللہ allah
ماشاءاللہ mashallah mashaallah
سبحان subhan
الحمدللہ alhamdulillah
آمین ameen amin
دعا dua
عید eid
مبارک mubarak
رمضان ramzan
جمعہ jumma juma
کرنا karna
کرو karo
کریں karein karen
کر kar
کرتا karta
کرتی karti
کرتے kartay karte
جانا jana
جاؤ jao
جا ja
گیا gaya gya
گئی gayi gai
گئے gaye gae
آنا aana ana
آؤ aao ao
آیا aaya aya
آئی aayi aai
آ aa
دیکھو dekho
دیکھ dekh
دیکھا dekha
سنو suno
سن sun
بولو bolo
بول bol
بتاؤ batao
بتا bata
کھانا khana
کھاؤ khao
پینا peena
سونا sona
اٹھو utho
چلو chalo
چل chal
رکو ruko
بیٹھو baitho
لو lo
دو do
دے de
دیا diya
لیا liya
ملنا milna
ملو milo
مل mil
سوچو socho
سمجھ samajh
سمجھو samjho
پتا pata
چاہیے chahiye chahye
چاہتا chahta
سکتا sakta
سکتی sakti
رہا raha
رہی rahi
رہے rahay rahe
ہوا hua
ہوئی hui
ہوگا hoga
ہوگی hogi
گا ga
گی gi
مت mat
نا na
بس bas
مزہ maza mazaa
مزے mazay maze
پاگل pagal
بیوقوف bewakoof
چپ chup
جلدی jaldi
آرام aaram
ٹھیک theek thik
غلط ghalat galat
سچ sach
جھوٹ jhoot
بات baat
باتیں baatein
کام kaam
گھر ghar
پیسے paisay paise
وقت waqt
زندگی zindagi
دنیا duniya
پانی pani paani
چائے chai chaye
روٹی roti
بھوک bhook
نیند neend
سردی sardi
گرمی garmi
بارش barish
آنکھ aankh
آنکھیں aankhen
چہرہ chehra
ہاتھ haath
دماغ dimagh
لڑکا larka
لڑکی larki
لڑکے larkay
شادی shadi
دلہن dulhan
میرا mera
میری meri
میرے mere meray
تیرا tera
تیری teri
تیرے tere teray
تمہارا tumhara
تمہاری tumhari
تمہارے tumharay tumhare
آپ_کا aapka apka
آپ_کی aapki apki
ہمارا hamara
ہماری hamari
مجھے mujhe mujhay
تجھے tujhe
ہمیں humein
تمہیں tumhein
مجھ mujh
تجھ tujh
خود khud
اپنا apna
اپنی apni
اپنے apne apnay
ایک aik ek
تین teen
چار char
پانچ panch
ہزار hazar
جیسے jaise jese
ویسے waise wese
ایسا aisa
ایسی aisi
ایسے aise
یہاں yahan
وہاں wahan
ادھر idhar udhar
اوپر upar oopar
نیچے neeche
اندر andar
باہر bahar
سارا sara
ساری saari
پورا poora
لیکن lekin
مگر magar
کیونکہ kyunke kyunki
اگر agar
تب tab
جب jab
جو jo
جس jis
خیال khayal khyal
خیر khair
فکر fikar fikr
ڈر dar
ہنسی hansi
رونا rona
بہترین behtareen
شاندار shandar
خوبصورت khubsurat khoobsurat
جناب janab
صاحب sahab sahib
بابا baba
چاچا chacha
ماموں mamu mamoo
خالہ khala
نانی nani
دادی dadi
پاکستان pakistan
زندہ zinda
زندہ_باد zindabad
کرکٹ cricket
اوئے oye oy
ابے abay abe
ارے arey
ہائے haye
جانو jaanu janu
جانی jani
سالگرہ salgirah
"""
}
