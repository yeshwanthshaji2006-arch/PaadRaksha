package `in`.paadraksha.app.explain

import `in`.paadraksha.app.rules.Category
import `in`.paadraksha.app.rules.Reason

enum class AppLanguage(val tag: String, val ttsTag: String, val englishName: String) {
    EN("en", "en-IN", "English"),
    TA("ta", "ta-IN", "Tamil"),
    HI("hi", "hi-IN", "Hindi"),
    TE("te", "te-IN", "Telugu"),
    KN("kn", "kn-IN", "Kannada"),
    ML("ml", "ml-IN", "Malayalam");

    // Only these languages have a generation safety vocabulary.
    val supportsGemma: Boolean get() = this == EN || this == TA || this == HI

    companion object {
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: EN
    }
}

/**
 * Hand-written explanations, always available (no model needed). Used when Gemma is absent,
 * slow or fails. Simple words, short sentences. Tamil and Hindi need native-speaker review
 * (listed in STATUS.md). {date} is replaced with the next-check date.
 */
object FallbackText {

    fun explain(category: Category, reasons: List<Reason>, date: String, lang: AppLanguage): String {
        val first = reasons.mapNotNull { reasonLine(it, lang) }.distinct().joinToString(" ")
        val body = categoryLines(category, lang)
        return listOf(first, body).filter { it.isNotBlank() }.joinToString(" ").replace("{date}", date)
    }

    fun reasonLine(r: Reason, lang: AppLanguage): String? = when (lang) {
        AppLanguage.EN -> when (r) {
            Reason.THRESHOLD_BELOW_RANGE -> "The estimated threshold was below the weakest vibration this phone can produce."
            Reason.THRESHOLD_NORMAL -> "Your foot felt the vibration well today."
            Reason.THRESHOLD_BORDERLINE -> "Your foot needed a slightly stronger vibration than expected."
            Reason.THRESHOLD_HIGH -> "Your foot needed a much stronger vibration than expected."
            Reason.WOUND_FLAG -> "The photo showed an area on the sole that a health worker should look at."
            Reason.PAST_ULCER, Reason.PAST_AMPUTATION -> "Because you had a foot ulcer or amputation before, your feet need regular care by a clinician."
            Reason.SYMPTOMS -> "You told us about numbness or burning in your feet."
            Reason.UNRELIABLE_AFTER_REPEAT, Reason.CANNOT_TEST_AFTER_REPEAT -> "We could not get a clear result, even after repeating the test."
            Reason.UNRELIABLE_FIRST, Reason.CANNOT_TEST_FIRST -> null
        }
        AppLanguage.TE -> when (r) {
            Reason.THRESHOLD_BELOW_RANGE -> "ఈ ఫోన్ ఉత్పత్తి చేయగల బలహీనమైన కంపనం కంటే తక్కువ అంచనా వేసిన ప్రవేశం ఉంది."
            Reason.THRESHOLD_NORMAL -> "మీ అడుగు ఈ రోజు బాగా వైబ్రేషన్ భావించాడు."
            Reason.THRESHOLD_BORDERLINE -> "మీ అడుగు ఊహించిన దాని కంటే కొద్దిగా బలమైన కంపనం అవసరం."
            Reason.THRESHOLD_HIGH -> "మీ అడుగు ఊహించిన దాని కంటే చాలా బలమైన కంపనం అవసరం."
            Reason.WOUND_FLAG -> "ఈ ఫోటోలో ఒక ఆరోగ్య కార్యకర్త చూడవలసిన ఒక ప్రాంతం ఉంది."
            Reason.PAST_ULCER, Reason.PAST_AMPUTATION -> "మీ పాదాలకు క్రమం తప్పకుండా వైద్యుడి చికిత్స అవసరం."
            Reason.SYMPTOMS -> "మీరు మాకు numbness లేదా మీ అడుగుల లో బర్నింగ్ గురించి చెప్పారు."
            Reason.UNRELIABLE_AFTER_REPEAT, Reason.CANNOT_TEST_AFTER_REPEAT -> "మేము పరీక్షను పునరావృతం చేసిన తర్వాత కూడా స్పష్టమైన ఫలితాన్ని పొందలేకపోయాము."
            Reason.UNRELIABLE_FIRST, Reason.CANNOT_TEST_FIRST -> null
        }
        AppLanguage.KN -> when (r) {
            Reason.THRESHOLD_BELOW_RANGE -> "ಅಂದಾಜು ಮಿತಿ ಈ ಫೋನ್ ಉತ್ಪಾದಿಸಬಹುದಾದ ಅತ್ಯಂತ ದುರ್ಬಲವಾದ ಕಂಪನಕ್ಕಿಂತ ಕೆಳಗಿತ್ತು."
            Reason.THRESHOLD_NORMAL -> "ನಿಮ್ಮ ಪಾದವು ಇಂದು ಆ ಕಂಪನವನ್ನು ಚೆನ್ನಾಗಿ ಅನುಭವಿಸಿತು."
            Reason.THRESHOLD_BORDERLINE -> "ನಿಮ್ಮ ಪಾದವು ನಿರೀಕ್ಷೆಗಿಂತ ಸ್ವಲ್ಪ ಬಲವಾದ ಕಂಪನಕ್ಕೆ ಅಗತ್ಯವಾಗಿತ್ತು."
            Reason.THRESHOLD_HIGH -> "ನಿಮ್ಮ ಪಾದವು ನಿರೀಕ್ಷೆಗಿಂತಲೂ ಹೆಚ್ಚು ಬಲವಾದ ಕಂಪನಕ್ಕೆ ಅಗತ್ಯವಾಗಿತ್ತು."
            Reason.WOUND_FLAG -> "ಈ ಫೋಟೋದಲ್ಲಿ ಆರೋಗ್ಯ ಕಾರ್ಯಕರ್ತರು ನೋಡಲೇಬೇಕಾದ ಒಂದು ಪ್ರದೇಶವನ್ನು ತೋರಿಸಲಾಗಿದೆ."
            Reason.PAST_ULCER, Reason.PAST_AMPUTATION -> "ನಿಮ್ಮ ಪಾದದ ಹುಣ್ಣು ಅಥವಾ ಅಂಪುಟೇಶನ್ ಇದ್ದುದರಿಂದ, ನಿಮ್ಮ ಪಾದಗಳಿಗೆ ನಿಯಮಿತ ವೈದ್ಯಕೀಯ ಆರೈಕೆಯ ಅಗತ್ಯವಿರುತ್ತದೆ."
            Reason.SYMPTOMS -> "ನಿಮ್ಮ ಪಾದಗಳಲ್ಲಿ ಅಸ್ವಸ್ಥತೆ ಅಥವಾ ಬರ್ನಿಂಗ್ ಬಗ್ಗೆ ನೀವು ನಮಗೆ ಹೇಳಿದ್ದೀರಿ."
            Reason.UNRELIABLE_AFTER_REPEAT, Reason.CANNOT_TEST_AFTER_REPEAT -> "ಪರೀಕ್ಷೆಯನ್ನು ಪುನರಾವರ್ತಿಸಿದ ನಂತರವೂ ನಮಗೆ ಸ್ಪಷ್ಟ ಫಲಿತಾಂಶ ಸಿಗಲಿಲ್ಲ."
            Reason.UNRELIABLE_FIRST, Reason.CANNOT_TEST_FIRST -> null
        }
        AppLanguage.ML -> when (r) {
            Reason.THRESHOLD_BELOW_RANGE -> "ഈ ഫോണിന് ഉല് പ്പാദിപ്പിക്കാവുന്ന ഏറ്റവും ദുർബലമായ വൈബ്രേഷന് റെ താഴ്ന്ന നിരക്കാണ് കണക്കാക്കിയിരുന്നത്."
            Reason.THRESHOLD_NORMAL -> "ഇന്ന് നിന്റെ കാലിന് ഈ വൈബ്രേഷൻ നന്നായി അനുഭവപ്പെട്ടു."
            Reason.THRESHOLD_BORDERLINE -> "നിങ്ങളുടെ കാലിന് പ്രതീക്ഷിച്ചതിലും അല്പം ശക്തമായ ഒരു വൈബ്രേഷന് ആവശ്യമായിരുന്നു."
            Reason.THRESHOLD_HIGH -> "പ്രതീക്ഷിച്ചതിലും ശക്തമായ ഒരു വൈബ്രേഷന് നിങ്ങളുടെ കാലിന് ആവശ്യമായിരുന്നു."
            Reason.WOUND_FLAG -> "ഒരു ആരോഗ്യ പ്രവർത്തകന് നോക്കേണ്ട ഒരു മേഖലയാണ് ഫോട്ടോയിൽ കാണിച്ചത്."
            Reason.PAST_ULCER, Reason.PAST_AMPUTATION -> "നിങ്ങളുടെ കാലുകൾക്ക് പതിവായി ഒരു ക്ലിനിക് ഡോക്ടറുടെ പരിചരണം ആവശ്യമാണ്."
            Reason.SYMPTOMS -> "നീ ഞങ്ങളോട് പറഞ്ഞു, നിന്റെ കാലുകൾ കത്തുന്നതോ മയങ്ങുന്നതോ ആണെന്ന്."
            Reason.UNRELIABLE_AFTER_REPEAT, Reason.CANNOT_TEST_AFTER_REPEAT -> "പരിശോധന ആവർത്തിച്ചാലും വ്യക്തമായ ഫലം ലഭിച്ചില്ല."
            Reason.UNRELIABLE_FIRST, Reason.CANNOT_TEST_FIRST -> null
        }
        AppLanguage.TA -> when (r) {
            Reason.THRESHOLD_BELOW_RANGE -> "மதிப்பிடப்பட்ட உணர்வு வரம்பு இந்தப் போனின் மிக மெலிதான அதிர்வையும் விடக் குறைவு."
            Reason.THRESHOLD_NORMAL -> "இன்று உங்கள் பாதம் அதிர்வை நன்றாக உணர்ந்தது."
            Reason.THRESHOLD_BORDERLINE -> "உங்கள் பாதத்திற்கு எதிர்பார்த்ததை விட சற்று வலுவான அதிர்வு தேவைப்பட்டது."
            Reason.THRESHOLD_HIGH -> "உங்கள் பாதத்திற்கு எதிர்பார்த்ததை விட மிக வலுவான அதிர்வு தேவைப்பட்டது."
            Reason.WOUND_FLAG -> "புகைப்படத்தில் உள்ளங்காலில் ஒரு இடத்தை சுகாதாரப் பணியாளர் பார்க்க வேண்டும்."
            Reason.PAST_ULCER, Reason.PAST_AMPUTATION -> "முன்பு உங்களுக்கு பாதப் புண் அல்லது உறுப்பு நீக்கம் இருந்ததால், உங்கள் பாதங்களை மருத்துவர் தொடர்ந்து பார்க்க வேண்டும்."
            Reason.SYMPTOMS -> "உங்கள் பாதங்களில் மரத்துப்போதல் அல்லது எரிச்சல் இருப்பதாகச் சொன்னீர்கள்."
            Reason.UNRELIABLE_AFTER_REPEAT, Reason.CANNOT_TEST_AFTER_REPEAT -> "மீண்டும் செய்த பிறகும் தெளிவான முடிவு கிடைக்கவில்லை."
            Reason.UNRELIABLE_FIRST, Reason.CANNOT_TEST_FIRST -> null
        }
        AppLanguage.HI -> when (r) {
            Reason.THRESHOLD_BELOW_RANGE -> "अनुमानित स्तर इस फ़ोन के सबसे हल्के कंपन से भी कम है।"
            Reason.THRESHOLD_NORMAL -> "आज आपके पैर ने कंपन को अच्छी तरह महसूस किया।"
            Reason.THRESHOLD_BORDERLINE -> "आपके पैर को उम्मीद से थोड़ा तेज़ कंपन चाहिए था।"
            Reason.THRESHOLD_HIGH -> "आपके पैर को उम्मीद से बहुत तेज़ कंपन चाहिए था।"
            Reason.WOUND_FLAG -> "फ़ोटो में तलवे पर एक जगह दिखी, जिसे स्वास्थ्य कर्मी को देखना चाहिए।"
            Reason.PAST_ULCER, Reason.PAST_AMPUTATION -> "पहले आपको पैर में घाव हुआ था या अंग काटना पड़ा था, इसलिए आपके पैरों की नियमित जाँच डॉक्टर से ज़रूरी है।"
            Reason.SYMPTOMS -> "आपने बताया कि आपके पैरों में सुन्नपन या जलन होती है।"
            Reason.UNRELIABLE_AFTER_REPEAT, Reason.CANNOT_TEST_AFTER_REPEAT -> "दोबारा करने के बाद भी साफ़ नतीजा नहीं मिला।"
            Reason.UNRELIABLE_FIRST, Reason.CANNOT_TEST_FIRST -> null
        }
    }

    fun categoryLines(c: Category, lang: AppLanguage): String = when (lang) {
        AppLanguage.EN -> when (c) {
            Category.NORMAL -> "This result is in the normal range. Look at your feet every day and always wear footwear. Come back for a check on {date}."
            Category.MONITOR -> "This is not a diagnosis, but we should watch it. Please ask for a monofilament check at your next clinic visit. Look at your feet every day, always wear footwear, and come back by {date}."
            Category.REFER -> "Please see a clinician by {date} for a 10 g monofilament or tuning-fork test. This is not a diagnosis. Until then, look at your feet every day, never walk barefoot, and keep any wound clean and covered."
            Category.REPEAT -> "We could not get a clear result this time. This is not your fault. Please rest for a minute and we will repeat the test."
        }
        AppLanguage.TE -> when (c) {
            Category.NORMAL -> "ఈ ఫలితం సాధారణ పరిధిలో ఉంది. మీ అడుగుల ప్రతి రోజు చూడండి మరియు ఎల్లప్పుడూ బూట్లు ధరించండి. తనిఖీ కోసం తిరిగి {date}."
            Category.MONITOR -> "ఇది రోగ నిర్ధారణ కాదు, కానీ మనం దానిని జాగ్రత్తగా చూసుకోవాలి. దయచేసి మీ తదుపరి క్లినిక్ సందర్శనలో మోనోఫైలమెంట్ తనిఖీని అడగండి. ప్రతిరోజూ మీ అడుగులను చూడండి, ఎల్లప్పుడూ పాదరక్షలు ధరించండి, {date}."
            Category.REFER -> "దయచేసి ఒక వైద్యుడు చూడండి {date} 10 గ్రాముల మోనోఫిలమెంట్ లేదా ట్యూనింగ్ ఫోర్క్ పరీక్ష కోసం. ఇది నిర్ధారణ కాదు. అప్పటి వరకు, మీ అడుగుల ప్రతి రోజు చూడండి, ఎడమ పాదాలతో ఎప్పుడూ నడవకండి, మరియు ఏ గాయం శుభ్రంగా మరియు కప్పబడి ఉంచండి."
            Category.REPEAT -> "ఈసారి స్పష్టమైన ఫలితం లభించలేదు. ఇది మీ తప్పు కాదు. దయచేసి ఒక నిమిషం విశ్రాంతి తీసుకోండి మరియు మేము పరీక్షను పునరావృతం చేస్తాము."
        }
        AppLanguage.KN -> when (c) {
            Category.NORMAL -> "ಈ ಫಲಿತಾಂಶವು ಸಾಮಾನ್ಯ ವ್ಯಾಪ್ತಿಯಲ್ಲಿದೆ. ಪ್ರತಿದಿನ ನಿಮ್ಮ ಪಾದಗಳನ್ನು ನೋಡಿ ಮತ್ತು ಯಾವಾಗಲೂ ಶೂಗಳನ್ನು ಧರಿಸಿ {date}."
            Category.MONITOR -> "ಇದು ರೋಗನಿರ್ಣಯವಲ್ಲ, ಆದರೆ ನಾವು ಅದನ್ನು ನೋಡಿಕೊಳ್ಳಬೇಕು. ದಯವಿಟ್ಟು ನಿಮ್ಮ ಮುಂದಿನ ಕ್ಲಿನಿಕ್ ಭೇಟಿಯಲ್ಲಿ ಏಕ-ಸಾಲನ್ನು ಪರೀಕ್ಷಿಸಲು ಕೇಳಿ. ನಿಮ್ಮ ಪಾದಗಳನ್ನು ಪ್ರತಿದಿನ ನೋಡಿ, ಯಾವಾಗಲೂ ಶೂಗಳನ್ನು ಧರಿಸಿ, {date}."
            Category.REFER -> "ದಯವಿಟ್ಟು ವೈದ್ಯರನ್ನು ಭೇಟಿ ಮಾಡಿ {date} 10 ಗ್ರಾಂ ಏಕಸಂಬಂಧಿ ಅಥವಾ ಟ್ಯೂನಿಂಗ್ ಫೋರ್ಕ್ ಪರೀಕ್ಷೆಗಾಗಿ. ಇದು ರೋಗನಿರ್ಣಯವಲ್ಲ. ತನಕ ನಿಮ್ಮ ಪಾದಗಳನ್ನು ಪ್ರತಿದಿನ ನೋಡಿ, ಎಂದಿಗೂ ಬರಿಗಾಲಿನಿಂದ ನಡೆಯಬೇಡಿ, ಮತ್ತು ಯಾವುದೇ ಗಾಯವನ್ನು ಸ್ವಚ್ಛವಾಗಿ ಮತ್ತು ಮುಚ್ಚಿಟ್ಟುಕೊಳ್ಳಿ."
            Category.REPEAT -> "ಈ ಬಾರಿ ನಮಗೆ ಸ್ಪಷ್ಟ ಫಲಿತಾಂಶ ಸಿಗಲಿಲ್ಲ. ಇದು ನಿಮ್ಮ ತಪ್ಪು ಅಲ್ಲ. ದಯವಿಟ್ಟು ಒಂದು ನಿಮಿಷ ವಿಶ್ರಾಂತಿ ಮಾಡಿ ಮತ್ತು ನಾವು ಪರೀಕ್ಷೆಯನ್ನು ಪುನರಾವರ್ತಿಸುತ್ತೇವೆ."
        }
        AppLanguage.ML -> when (c) {
            Category.NORMAL -> "ഈ ഫലം സാധാരണ പരിധിയിലാണ്. എല്ലാ ദിവസവും നിങ്ങളുടെ കാൽ നോക്കൂ. എല്ലായ്പ്പോഴും ഷൂസ് ധരിക്കുക {date}."
            Category.MONITOR -> "ഇത് ഒരു രോഗനിർണയം അല്ല, പക്ഷെ നമ്മൾ അത് ശ്രദ്ധിക്കണം. ദയവായി അടുത്ത ക്ലിനിക്കിൽ ഒരു മോണോഫിലമെന്റ് പരിശോധന നടത്തുക. നിങ്ങളുടെ കാലുകൾ ദിവസവും നോക്കൂ, എല്ലായ്പ്പോഴും ഷൂസ് ധരിക്കുക, {date}."
            Category.REFER -> "ദയവായി ഒരു ക്ലിനിക്കറെ കാണുക {date} ഒരു 10 ഗ്രാം മോണോഫിലമെന്റ് അല്ലെങ്കിൽ ട്യൂണിംഗ് ഫോർക്ക് ടെസ്റ്റ്. ഇത് ഒരു രോഗനിർണയം അല്ല. അതുവരെ എല്ലാ ദിവസവും നിങ്ങളുടെ കാലുകൾ പരിശോധിക്കുക, ഒരിക്കലും നഗ്നനാൽ നടക്കരുത്, മുറിവുകൾ വൃത്തിയായി സൂക്ഷിക്കുക."
            Category.REPEAT -> "ഇത്തവണ ഒരു വ്യക്തമായ ഫലം ലഭിച്ചില്ല. ഇത് നിങ്ങളുടെ തെറ്റല്ല. ദയവായി ഒരു മിനിറ്റ് വിശ്രമിക്കുക."
        }
        AppLanguage.TA -> when (c) {
            Category.NORMAL -> "இந்த முடிவு இயல்பான அளவில் உள்ளது. தினமும் உங்கள் பாதங்களைப் பாருங்கள், எப்போதும் காலணி அணியுங்கள். {date} அன்று மீண்டும் பரிசோதனைக்கு வாருங்கள்."
            Category.MONITOR -> "இது நோய் கண்டறிதல் அல்ல, ஆனால் கவனிக்க வேண்டும். அடுத்த முறை மருத்துவமனைக்குச் செல்லும்போது மோனோஃபிலமென்ட் பரிசோதனை கேளுங்கள். தினமும் பாதங்களைப் பாருங்கள், எப்போதும் காலணி அணியுங்கள், {date} க்குள் மீண்டும் வாருங்கள்."
            Category.REFER -> "{date} க்குள் மருத்துவரிடம் சென்று 10 கிராம் மோனோஃபிலமென்ட் அல்லது டியூனிங் ஃபோர்க் பரிசோதனை செய்துகொள்ளுங்கள். இது நோய் கண்டறிதல் அல்ல. அதுவரை தினமும் பாதங்களைப் பாருங்கள், வெறுங்காலுடன் நடக்காதீர்கள், காயம் இருந்தால் சுத்தமாக மூடி வையுங்கள்."
            Category.REPEAT -> "இந்த முறை தெளிவான முடிவு கிடைக்கவில்லை. இது உங்கள் தவறு அல்ல. ஒரு நிமிடம் ஓய்வெடுங்கள், மீண்டும் பரிசோதனை செய்வோம்."
        }
        AppLanguage.HI -> when (c) {
            Category.NORMAL -> "यह नतीजा सामान्य सीमा में है। रोज़ अपने पैरों को देखें और हमेशा जूते-चप्पल पहनें। {date} को फिर से जाँच के लिए आएँ।"
            Category.MONITOR -> "यह बीमारी की पहचान नहीं है, लेकिन इस पर नज़र रखनी है। अगली बार अस्पताल जाएँ तो मोनोफिलामेंट जाँच करवाएँ। रोज़ पैरों को देखें, हमेशा जूते-चप्पल पहनें, और {date} तक फिर आएँ।"
            Category.REFER -> "{date} तक डॉक्टर से 10 ग्राम मोनोफिलामेंट या ट्यूनिंग फ़ोर्क जाँच करवाएँ। यह बीमारी की पहचान नहीं है। तब तक रोज़ पैर देखें, नंगे पैर न चलें, और कोई घाव हो तो उसे साफ़ और ढककर रखें।"
            Category.REPEAT -> "इस बार साफ़ नतीजा नहीं मिला। इसमें आपकी कोई गलती नहीं है। एक मिनट आराम करें, हम जाँच दोबारा करेंगे।"
        }
    }
}
