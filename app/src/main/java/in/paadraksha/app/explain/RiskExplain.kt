package `in`.paadraksha.app.explain

import `in`.paadraksha.app.rules.Action
import `in`.paadraksha.app.rules.Category
import `in`.paadraksha.app.rules.Disposition
import `in`.paadraksha.app.rules.Finding
import `in`.paadraksha.app.rules.RiskDecision
import `in`.paadraksha.app.rules.Status
import `in`.paadraksha.app.rules.ToePulseResult

/** What Gemma and the fallback text may see about one screening. No name, no patient ID, no internal grade. */
data class RiskExplainInput(
    /** NORMAL / MONITOR / REFER; null = the nerve test must be repeated. */
    val status: Status?,
    /** Some check could not be done. */
    val incomplete: Boolean,
    val disposition: Disposition,
    val nerve: Category,
    val lops: Finding,
    val pad: Finding,
    val woundFlag: Boolean?,
    val deformity: Boolean,
    val highRiskHistory: Boolean,
    val limitedLadder: Boolean,
    val nextCheckDate: String,
    val language: AppLanguage,
    val toePulse: ToePulseResult = ToePulseResult.NOT_DONE,
) {
    companion object {
        fun of(r: RiskDecision, woundFlag: Boolean?, limitedLadder: Boolean, date: String, lang: AppLanguage, toePulse: ToePulseResult = ToePulseResult.NOT_DONE) = RiskExplainInput(
            r.status, r.incomplete, r.disposition, r.nerve.category, r.lops, r.pad, woundFlag,
            r.deformity, r.highRiskHistory, limitedLadder, date, lang, toePulse,
        )
    }
}

/**
 * Hand-written result text and safety lines in English, Tamil and Hindi: the fixed, validated
 * templates. Always shown first; Gemma's text only adds "More explanation" underneath. The safety
 * lines (monofilament, pulse / Doppler check, daily foot checks) ALWAYS come from here, never from Gemma.
 * Tamil and Hindi: need native-speaker review (STATUS.md).
 */
object RiskText {

    /** The three result words, in the same words the result card shows. */
    val statusWords: Map<AppLanguage, Map<Status, String>> = mapOf(
        AppLanguage.EN to mapOf(Status.NORMAL to "normal", Status.MONITOR to "monitor", Status.REFER to "refer"),
        AppLanguage.TA to mapOf(Status.NORMAL to "இயல்பு", Status.MONITOR to "கவனிக்க", Status.REFER to "மருத்துவரிடம் அனுப்பு"),
        AppLanguage.HI to mapOf(Status.NORMAL to "सामान्य", Status.MONITOR to "नज़र रखें", Status.REFER to "डॉक्टर के पास भेजें"),
    )

    /** Old risk-level words. The app no longer uses them; the validator rejects them in Gemma text. */
    val oldLevelWords: Map<AppLanguage, List<String>> = mapOf(
        AppLanguage.EN to listOf("very low risk", "low risk", "moderate risk", "high risk", "risk level"),
        AppLanguage.TA to listOf("மிகக் குறைந்த அபாயம்", "குறைந்த அபாயம்", "மிதமான அபாயம்", "அதிக அபாயம்"),
        AppLanguage.HI to listOf("बहुत कम जोखिम", "कम जोखिम", "मध्यम जोखिम", "उच्च जोखिम"),
    )

    fun summary(i: RiskExplainInput): String {
        val l = i.language
        val status = i.status ?: return when (l) {
            AppLanguage.EN -> "We could not get a clear result this time. This is not your fault. Please rest for a minute and we will repeat the test."
            AppLanguage.TE -> "ఈసారి స్పష్టమైన ఫలితం లభించలేదు. ఇది మీ తప్పు కాదు. దయచేసి ఒక నిమిషం విశ్రాంతి తీసుకోండి మరియు మేము పరీక్షను పునరావృతం చేస్తాము."
            AppLanguage.KN -> "ಈ ಬಾರಿ ನಮಗೆ ಸ್ಪಷ್ಟ ಫಲಿತಾಂಶ ಸಿಗಲಿಲ್ಲ. ಇದು ನಿಮ್ಮ ತಪ್ಪು ಅಲ್ಲ. ದಯವಿಟ್ಟು ಒಂದು ನಿಮಿಷ ವಿಶ್ರಾಂತಿ ಮಾಡಿ ಮತ್ತು ನಾವು ಪರೀಕ್ಷೆಯನ್ನು ಪುನರಾವರ್ತಿಸುತ್ತೇವೆ."
            AppLanguage.ML -> "ഇത്തവണ ഒരു വ്യക്തമായ ഫലം ലഭിച്ചില്ല. ഇത് നിങ്ങളുടെ തെറ്റല്ല. ദയവായി ഒരു മിനിറ്റ് വിശ്രമിക്കുക."
            AppLanguage.TA -> "இந்த முறை தெளிவான முடிவு கிடைக்கவில்லை. இது உங்கள் தவறு அல்ல. ஒரு நிமிடம் ஓய்வெடுங்கள், மீண்டும் பரிசோதனை செய்வோம்."
            AppLanguage.HI -> "इस बार साफ़ नतीजा नहीं मिला। इसमें आपकी कोई गलती नहीं है। एक मिनट आराम करें, हम जाँच दोबारा करेंगे।"
        }
        val s = ArrayList<String>()
        s += when (status) {
            Status.NORMAL -> when (l) {
                AppLanguage.EN -> "Result: Normal. All checks done today were fine."
                AppLanguage.TE -> "ఫలితం సాధారణం. ఈరోజు చేసిన పరీక్షలన్నీ బాగున్నాయి."
                AppLanguage.KN -> "ಫಲಿತಾಂಶ ಸಾಮಾನ್ಯ. ಇಂದು ಮಾಡಿದ ಎಲ್ಲ ಪರೀಕ್ಷೆಗಳು ಸರಿಯಾಗಿವೆ."
                AppLanguage.ML -> "ഫലം സാധാരണ. ഇന്ന് നടത്തിയ പരിശോധനകളെല്ലാം തൃപ്തികരമാണ്."
                AppLanguage.TA -> "முடிவு: இயல்பு. இன்று செய்த எல்லா சோதனைகளும் சரியாக இருந்தன."
                AppLanguage.HI -> "नतीजा: सामान्य। आज की सभी जाँचें ठीक रहीं।"
            }
            Status.MONITOR -> when (l) {
                AppLanguage.EN -> "Result: Monitor. Please come back for a check sooner than usual."
                AppLanguage.TE -> "ఫలితాన్ని గమనించాలి. సాధారణం కంటే ముందుగా మళ్లీ పరీక్ష చేయించుకోండి."
                AppLanguage.KN -> "ಫಲಿತಾಂಶ ಗಮನಿಸಿ. ಸಾಮಾನ್ಯಕ್ಕಿಂತ ಬೇಗ ಮತ್ತೆ ಪರೀಕ್ಷಿಸಿಕೊಳ್ಳಿ."
                AppLanguage.ML -> "ഫലം നിരീക്ഷിക്കുക. പതിവിലും നേരത്തെ വീണ്ടും പരിശോധിക്കുക."
                AppLanguage.TA -> "முடிவு: கவனிக்க. வழக்கத்தை விட சீக்கிரம் மீண்டும் பரிசோதனைக்கு வாருங்கள்."
                AppLanguage.HI -> "नतीजा: नज़र रखें। कृपया सामान्य से जल्दी दोबारा जाँच के लिए आएँ।"
            }
            Status.REFER -> when (l) {
                AppLanguage.EN -> "Result: Refer. Please see a health worker or doctor for a foot exam."
                AppLanguage.TE -> "వైద్యుడిని కలవండి. ఆరోగ్య కార్యకర్త లేదా వైద్యుడితో పాదాన్ని పరీక్ష చేయించుకోండి."
                AppLanguage.KN -> "ವೈದ್ಯರನ್ನು ಭೇಟಿ ಮಾಡಿ. ಆರೋಗ್ಯ ಕಾರ್ಯಕರ್ತರು ಅಥವಾ ವೈದ್ಯರಿಂದ ಪಾದ ಪರೀಕ್ಷಿಸಿಕೊಳ್ಳಿ."
                AppLanguage.ML -> "ഡോക്ടറെ കാണുക. ആരോഗ്യപ്രവർത്തകനെയോ ഡോക്ടറെയോ കണ്ട് പാദം പരിശോധിപ്പിക്കുക."
                AppLanguage.TA -> "முடிவு: மருத்துவரிடம் அனுப்பு. பாதப் பரிசோதனைக்கு சுகாதாரப் பணியாளர் அல்லது மருத்துவரைப் பாருங்கள்."
                AppLanguage.HI -> "नतीजा: डॉक्टर के पास भेजें। पैर की जाँच के लिए स्वास्थ्य कार्यकर्ता या डॉक्टर से मिलें।"
            }
        }
        if (i.lops == Finding.PRESENT) s += when (l) {
            AppLanguage.EN -> "Your foot did not feel the vibration well, so it may not feel a cut or a stone."
            AppLanguage.TE -> "మీ పాదం ఈ కంపనాన్ని బాగా అనుభూతి చెందలేదు, కాబట్టి అది ఒక కత్తిరింపు లేదా రాయిని అనుభూతి కాదు."
            AppLanguage.KN -> "ನಿಮ್ಮ ಪಾದವು ಕಂಪನವನ್ನು ಚೆನ್ನಾಗಿ ಅನುಭವಿಸಲಿಲ್ಲ, ಆದ್ದರಿಂದ ಅದು ಕಚ್ಚುವಿಕೆ ಅಥವಾ ಕಲ್ಲನ್ನು ಅನುಭವಿಸುವುದಿಲ್ಲ."
            AppLanguage.ML -> "നിങ്ങളുടെ കാലിന് ഈ വൈബ്രേഷൻ നന്നായി അനുഭവപ്പെട്ടില്ല, അതിനാൽ ഒരു മുറിവോ കല്ലോ അനുഭവപ്പെടില്ല."
            AppLanguage.TA -> "உங்கள் பாதம் அதிர்வை சரியாக உணரவில்லை, எனவே வெட்டு அல்லது கல் குத்துவதையும் உணராமல் போகலாம்."
            AppLanguage.HI -> "आपके पैर ने कंपन ठीक से महसूस नहीं किया, इसलिए कट या कंकड़ भी महसूस न हो।"
        }
        if (i.pad == Finding.PRESENT) s += when (l) {
            AppLanguage.EN -> "The foot pulses could not be felt."
            AppLanguage.TE -> "పాదాల పల్స్ ను అనుభూతి కాలేదు."
            AppLanguage.KN -> "ಪಾದದ ಉದ್ವೇಗವನ್ನು ಅನುಭವಿಸಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ."
            AppLanguage.ML -> "കാൽ പൾസുകൾ അനുഭവിക്കാനായില്ല."
            AppLanguage.TA -> "பாத நாடித்துடிப்பை உணர முடியவில்லை."
            AppLanguage.HI -> "पैर की नब्ज़ महसूस नहीं हुई।"
        }
        if (i.toePulse == ToePulseResult.FLAT || i.toePulse == ToePulseResult.ONE_SIDED) s += when (l) {
            AppLanguage.EN -> "The camera found a weak or one-sided toe pulse, so a pulse check is needed."
            AppLanguage.TE -> "కెమెరా ఒక బలహీనమైన లేదా ఒక వైపు వేలు పల్స్ కనుగొన్నారు, కాబట్టి ఒక పల్స్ తనిఖీ అవసరం."
            AppLanguage.KN -> "ಕ್ಯಾಮರಾವು ಒಂದು ಕಡೆ ಅಥವಾ ಒಂದು ಕಡೆ ಹೆಬ್ಬೆರಳಿನ ಪಲ್ಸ್ ಅನ್ನು ಕಂಡುಕೊಂಡಿದೆ, ಆದ್ದರಿಂದ ಪಲ್ಸ್ ಚೆಕ್ ಅಗತ್ಯವಿದೆ."
            AppLanguage.ML -> "ക്യാമറയിൽ ഒരു വശത്തുള്ള അല്ലെങ്കിൽ ഒരു വശത്തെ വിരലിലെ പൾസ് കണ്ടെത്തിയിട്ടുണ്ട്."
            AppLanguage.TA -> "கேமரா கால்விரல் நாடியை பலவீனமாக அல்லது ஒரு பக்கம் மட்டும் கண்டது, எனவே நாடிப் பரிசோதனை தேவை."
            AppLanguage.HI -> "कैमरे में पैर की उँगली की नब्ज़ कमज़ोर या एक तरफ़ ही मिली, इसलिए नब्ज़ की जाँच ज़रूरी है।"
        }
        if (i.woundFlag == true) s += when (l) {
            AppLanguage.EN -> "The photo showed a possible mark that must be looked at today."
            AppLanguage.TE -> "ఈ ఫోటోలో ఈ రోజు మనం చూడవలసిన ఒక సంకేతం కనిపిస్తోంది."
            AppLanguage.KN -> "ಈ ಫೋಟೋವು ಇಂದು ನೋಡಬೇಕಾದ ಒಂದು ಗುರುತು ತೋರಿಸಿದೆ."
            AppLanguage.ML -> "ഫോട്ടോയില് ഒരു സാധ്യതയുള്ള അടയാളം കാണിക്കുന്നുണ്ട്, അത് ഇന്ന് പരിശോധിക്കേണ്ടതുണ്ട്."
            AppLanguage.TA -> "புகைப்படத்தில் ஒரு அடையாளம் தெரிந்தது; அதை இன்றே பார்க்க வேண்டும்."
            AppLanguage.HI -> "फ़ोटो में एक निशान दिखा, जिसे आज ही दिखाना है।"
        }
        if (i.incomplete) s += when (l) {
            AppLanguage.EN -> "Some checks could not be done, so this result cannot be called normal."
            AppLanguage.TE -> "కొన్ని పరీక్షలు పూర్తి కాలేదు. ఫలితాన్ని సాధారణం అనలేము."
            AppLanguage.KN -> "ಕೆಲವು ಪರೀಕ್ಷೆಗಳು ಪೂರ್ಣವಾಗಿಲ್ಲ. ಫಲಿತಾಂಶವನ್ನು ಸಾಮಾನ್ಯ ಎನ್ನಲಾಗದು."
            AppLanguage.ML -> "ചില പരിശോധനകൾ പൂർത്തിയായില്ല. ഫലം സാധാരണമെന്ന് പറയാനാകില്ല."
            AppLanguage.TA -> "சில சோதனைகள் செய்ய முடியவில்லை, எனவே இந்த முடிவை இயல்பு என்று சொல்ல முடியாது."
            AppLanguage.HI -> "कुछ जाँचें नहीं हो सकीं, इसलिए इस नतीजे को सामान्य नहीं कहा जा सकता।"
        }
        if (i.limitedLadder) s += when (l) {
            AppLanguage.EN -> "This phone gives only a coarse vibration result."
            AppLanguage.TE -> "ఈ ఫోన్ కేవలం ఒక కఠినమైన వైబ్రేషన్ ఫలితం ఇస్తుంది."
            AppLanguage.KN -> "ಈ ಫೋನ್ ಕೇವಲ ಒರಟಾದ ಕಂಪನ ಫಲಿತಾಂಶವನ್ನು ನೀಡುತ್ತದೆ."
            AppLanguage.ML -> "ഈ ഫോണില് കേവലം ഒരു വലിയ വൈബ്രേഷൻ ഫലം മാത്രമേ ലഭിക്കൂ."
            AppLanguage.TA -> "இந்த போன் அதிர்வு முடிவை தோராயமாக மட்டுமே தரும்."
            AppLanguage.HI -> "यह फ़ोन कंपन का नतीजा केवल मोटे तौर पर देता है।"
        }
        s += when (l) {
            AppLanguage.EN -> "This is a screening, not a diagnosis. Next check: ${i.nextCheckDate}."
            AppLanguage.TE -> "ఇది ప్రాథమిక పరీక్ష, వ్యాధి నిర్ధారణ కాదు. తదుపరి పరీక్ష ${i.nextCheckDate}."
            AppLanguage.KN -> "ಇದು ಪ್ರಾಥಮಿಕ ತಪಾಸಣೆ, ರೋಗನಿರ್ಣಯವಲ್ಲ. ಮುಂದಿನ ಪರೀಕ್ಷೆ ${i.nextCheckDate}."
            AppLanguage.ML -> "ഇത് പ്രാഥമിക പരിശോധനയാണ്, രോഗനിർണയമല്ല. അടുത്ത പരിശോധന ${i.nextCheckDate}."
            AppLanguage.TA -> "இது ஒரு பரிசோதனை மட்டுமே, நோய் கண்டறிதல் அல்ல. அடுத்த பரிசோதனை: ${i.nextCheckDate}."
            AppLanguage.HI -> "यह केवल जाँच है, बीमारी की पहचान नहीं। अगली जाँच: ${i.nextCheckDate}।"
        }
        return s.joinToString(" ")
    }

    fun safetyLine(a: Action, l: AppLanguage): String = when (l) {
        AppLanguage.EN -> when (a) {
            Action.WOUND_REFER_NOW -> "Possible skin mark in the photo. Have a clinician check it today."
            Action.MONOFILAMENT_EXAM -> "Get a 10 g monofilament exam by a health worker or doctor."
            Action.PULSE_DOPPLER_CHECK -> "Get a pulse check or Doppler test by a clinician."
            Action.REPEAT_NERVE_TEST -> "Repeat the vibration test now."
            Action.FOOTWEAR_DEFORMITY_REVIEW -> "Check footwear for this foot shape; ask about protective shoes."
            Action.DAILY_FOOT_CHECK -> "Check both feet every day for cuts, blisters and colour changes."
        }
        AppLanguage.TE -> when (a) {
            Action.WOUND_REFER_NOW -> "ఫోటోలో చర్మంపై మచ్చ ఉండవచ్చు. ఈరోజే వైద్యుడికి చూపించండి."
            Action.MONOFILAMENT_EXAM -> "ఆరోగ్య కార్యకర్త లేదా వైద్యుడితో 10 g మోనోఫిలమెంట్ పరీక్ష చేయించుకోండి."
            Action.PULSE_DOPPLER_CHECK -> "వైద్యుడితో నాడి లేదా డాప్లర్ పరీక్ష చేయించుకోండి."
            Action.REPEAT_NERVE_TEST -> "ఇప్పుడే కంపన పరీక్ష మళ్లీ చేయండి."
            Action.FOOTWEAR_DEFORMITY_REVIEW -> "పాదాల ఆకారం కోసం బూట్లు తనిఖీ చేయండి; రక్షణ బూట్లు గురించి అడగండి."
            Action.DAILY_FOOT_CHECK -> "కత్తిరించినట్లు, పొట్టలు మరియు రంగు మార్పుల కోసం రెండు పాదాలను ప్రతిరోజూ తనిఖీ చేయండి."
        }
        AppLanguage.KN -> when (a) {
            Action.WOUND_REFER_NOW -> "ಫೋಟೋದಲ್ಲಿ ಚರ್ಮದ ಮೇಲೆ ಗುರುತು ಇರಬಹುದು. ಇಂದೇ ವೈದ್ಯರಿಗೆ ತೋರಿಸಿ."
            Action.MONOFILAMENT_EXAM -> "ಆರೋಗ್ಯ ಕಾರ್ಯಕರ್ತರು ಅಥವಾ ವೈದ್ಯರಿಂದ 10 g ಮೊನೊಫಿಲಮೆಂಟ್ ಪರೀಕ್ಷೆ ಮಾಡಿಸಿಕೊಳ್ಳಿ."
            Action.PULSE_DOPPLER_CHECK -> "ವೈದ್ಯರಿಂದ ನಾಡಿ ಅಥವಾ ಡಾಪ್ಲರ್ ಪರೀಕ್ಷೆ ಮಾಡಿಸಿಕೊಳ್ಳಿ."
            Action.REPEAT_NERVE_TEST -> "ಈಗಲೇ ಕಂಪನ ಪರೀಕ್ಷೆ ಮತ್ತೆ ಮಾಡಿ."
            Action.FOOTWEAR_DEFORMITY_REVIEW -> "ಈ ಪಾದದ ಆಕಾರಕ್ಕಾಗಿ ಶೂಗಳನ್ನು ಪರಿಶೀಲಿಸಿ; ರಕ್ಷಣಾತ್ಮಕ ಶೂಗಳ ಬಗ್ಗೆ ಕೇಳಿ."
            Action.DAILY_FOOT_CHECK -> "ಕಟ್ಗಳು, ಬ್ಲಿಸ್ಟರ್ಗಳು ಮತ್ತು ಬಣ್ಣ ಬದಲಾವಣೆಗೆ ಎರಡೂ ಕಾಲುಗಳನ್ನು ಪ್ರತಿದಿನ ಪರಿಶೀಲಿಸಿ."
        }
        AppLanguage.ML -> when (a) {
            Action.WOUND_REFER_NOW -> "ഫോട്ടോയിൽ ചർമ്മത്തിൽ പാട് ഉണ്ടാകാം. ഇന്നുതന്നെ ഡോക്ടറെ കാണിക്കുക."
            Action.MONOFILAMENT_EXAM -> "ആരോഗ്യപ്രവർത്തകനെയോ ഡോക്ടറെയോ കണ്ട് 10 g മോണോഫിലമെന്റ് പരിശോധന നടത്തുക."
            Action.PULSE_DOPPLER_CHECK -> "ഡോക്ടറെ കണ്ട് നാഡിമിടിപ്പ് പരിശോധനയോ ഡോപ്ലർ പരിശോധനയോ നടത്തുക."
            Action.REPEAT_NERVE_TEST -> "ഇപ്പോൾ തന്നെ കമ്പന പരിശോധന ആവർത്തിക്കുക."
            Action.FOOTWEAR_DEFORMITY_REVIEW -> "കാലുകൾക്ക് ഈ രൂപം ഉണ്ടോ എന്ന് ചെരിപ്പു പരിശോധിക്കുക; സംരക്ഷണ ഷൂസ് ചോദിക്കുക."
            Action.DAILY_FOOT_CHECK -> "മുറിവുകൾ, ബലഹീനതകൾ, നിറം മാറ്റങ്ങൾ എന്നിവയ്ക്കായി രണ്ടു കാലുകളും ദിവസവും പരിശോധിക്കുക."
        }
        AppLanguage.TA -> when (a) {
            Action.WOUND_REFER_NOW -> "படத்தில் தோலில் ஒரு அடையாளம் இருக்கலாம். இன்றே மருத்துவரிடம் காட்டவும்."
            Action.MONOFILAMENT_EXAM -> "சுகாதாரப் பணியாளர் அல்லது மருத்துவரிடம் 10 கி மோனோஃபிலமென்ட் பரிசோதனை செய்யுங்கள்."
            Action.PULSE_DOPPLER_CHECK -> "மருத்துவரிடம் நாடித்துடிப்பு அல்லது டாப்ளர் பரிசோதனை செய்யுங்கள்."
            Action.REPEAT_NERVE_TEST -> "அதிர்வு சோதனையை இப்போதே மீண்டும் செய்யவும்."
            Action.FOOTWEAR_DEFORMITY_REVIEW -> "இந்த பாத வடிவத்திற்கு ஏற்ற காலணியை சரிபார்க்கவும்; பாதுகாப்பு காலணி பற்றி கேட்கவும்."
            Action.DAILY_FOOT_CHECK -> "வெட்டு, கொப்புளம், நிற மாற்றம் உள்ளதா என இரு பாதங்களையும் தினமும் பார்க்கவும்."
        }
        AppLanguage.HI -> when (a) {
            Action.WOUND_REFER_NOW -> "फ़ोटो में त्वचा पर निशान हो सकता है। आज ही डॉक्टर से जाँच कराएँ।"
            Action.MONOFILAMENT_EXAM -> "स्वास्थ्य कार्यकर्ता या डॉक्टर से 10 ग्राम मोनोफिलामेंट जाँच करवाएँ।"
            Action.PULSE_DOPPLER_CHECK -> "डॉक्टर से नब्ज़ या डॉप्लर जाँच करवाएँ।"
            Action.REPEAT_NERVE_TEST -> "कंपन जाँच अभी दोबारा करें।"
            Action.FOOTWEAR_DEFORMITY_REVIEW -> "इस पैर के आकार के लिए जूते जाँचें; सुरक्षात्मक जूतों के बारे में पूछें।"
            Action.DAILY_FOOT_CHECK -> "कटने, छाले और रंग बदलने के लिए रोज़ दोनों पैर देखें।"
        }
    }

    /** Text read aloud: summary, then every safety line. */
    fun spoken(i: RiskExplainInput, actions: List<Action>): String =
        (listOf(summary(i)) + actions.map { safetyLine(it, i.language) }).joinToString(" ")
}

/**
 * Checks Gemma's text before it is shown. Rejects:
 *  - empty output;
 *  - letters from another script (e.g. Chinese characters inside a Tamil sentence);
 *  - in Tamil and Hindi, stray English words (only a few medical words such as "Doppler" are allowed);
 *  - any risk level or level number, any old risk-level wording, or a result word other than the
 *    one the rules decided (Normal / Monitor / Refer);
 *  - diagnosis words, disease names, medicine names or doses.
 * "Not a diagnosis" style phrases are allowed. Rejected text is never shown: the fixed text stays.
 */
object OutputValidator {

    enum class Problem { EMPTY, WRONG_SCRIPT, STRAY_WORD, STATUS_MISMATCH, DIAGNOSIS_WORD }

    data class Result(val problems: Set<Problem>) { val ok: Boolean get() = problems.isEmpty() }

    private val allowedScripts: Map<AppLanguage, Set<Character.UnicodeScript>> = mapOf(
        AppLanguage.EN to setOf(Character.UnicodeScript.LATIN),
        AppLanguage.TA to setOf(Character.UnicodeScript.TAMIL, Character.UnicodeScript.LATIN),
        AppLanguage.HI to setOf(Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.LATIN),
    )

    /** English words allowed inside Tamil or Hindi text. */
    private val allowedLatin = setOf("doppler", "monofilament", "asha", "ok", "g", "paadraksha")

    private val negations = mapOf(
        AppLanguage.EN to listOf("not a diagnosis", "is not a diagnosis", "no diagnosis"),
        AppLanguage.TA to listOf("நோய் கண்டறிதல் அல்ல", "நோயறிதல் அல்ல"),
        AppLanguage.HI to listOf("बीमारी की पहचान नहीं", "निदान नहीं"),
    )

    private val banned = mapOf(
        AppLanguage.EN to listOf("diagnos", "neuropath", "peripheral arter", "arterial disease", "gangrene", "infection",
            "osteomyelitis", "ischemi", "ischaemi", "insulin", "metformin", "you have pad"),
        AppLanguage.TA to listOf("நோய் கண்டறிதல்", "நோயறிதல்", "நரம்பியல் நோய்", "நரம்பு நோய்", "நியூரோபதி", "கேங்க்ரீன்", "தொற்று", "இன்சுலின்"),
        AppLanguage.HI to listOf("निदान", "बीमारी की पहचान", "न्यूरोपैथी", "गैंग्रीन", "संक्रमण", "इंसुलिन", "मेटफॉर्मिन"),
    )

    private val levelNumber = mapOf(
        AppLanguage.EN to Regex("""(?i)\b(?:risk|level|grade)\s*(?:level\s*)?(?:is\s*)?([0-9])\b"""),
        AppLanguage.TA to Regex("""(?:அபாயம்|நிலை)\s*([0-9])"""),
        AppLanguage.HI to Regex("""(?:जोखिम|स्तर)\s*([0-9])"""),
    )
    private val dose = Regex("""(?i)\b\d+\s?(?:mg|ml|units?)\b""")
    private val latinWord = Regex("""\p{IsLatin}+""")

    /** [expected] null = no result word is allowed (repeat screen or a follow-up answer). */
    fun validate(text: String, lang: AppLanguage, expected: Status?): Result {
        if (!lang.supportsGemma) return Result(setOf(Problem.WRONG_SCRIPT))
        val p = HashSet<Problem>()
        val t = text.trim()
        if (t.isEmpty()) return Result(setOf(Problem.EMPTY))
        if (!scriptOk(t, lang)) p += Problem.WRONG_SCRIPT
        if (lang != AppLanguage.EN && hasStrayLatin(t)) p += Problem.STRAY_WORD
        if (mentionsOtherStatus(t, lang, expected)) p += Problem.STATUS_MISMATCH
        if (hasDiagnosisWord(t, lang)) p += Problem.DIAGNOSIS_WORD
        return Result(p)
    }

    fun scriptOk(t: String, lang: AppLanguage): Boolean {
        val ok = allowedScripts.getValue(lang)
        var i = 0
        while (i < t.length) {
            val cp = t.codePointAt(i)
            val s = Character.UnicodeScript.of(cp)
            if (s != Character.UnicodeScript.COMMON && s != Character.UnicodeScript.INHERITED && s !in ok) return false
            i += Character.charCount(cp)
        }
        return true
    }

    fun hasStrayLatin(t: String): Boolean = latinWord.findAll(t).any { it.value.lowercase() !in allowedLatin }

    private val resultWord = mapOf(
        AppLanguage.EN to "(?:result|outcome|category)",
        AppLanguage.TA to "முடிவு",
        AppLanguage.HI to "(?:नतीजा|परिणाम)",
    )

    /**
     * Any level number, any old risk-level wording, or a result stated as a word other than
     * [expected] ("result is Refer", "முடிவு: இயல்பு", or the English word in capitals, "REFER").
     * Ordinary use of a word ("monitor your feet daily") is allowed.
     */
    fun mentionsOtherStatus(t: String, lang: AppLanguage, expected: Status?): Boolean {
        if (levelNumber.getValue(lang).containsMatchIn(t)) return true
        val low = t.lowercase()
        if (RiskText.oldLevelWords.getValue(lang).any { it.lowercase() in low }) return true
        val lead = resultWord.getValue(lang)
        for ((st, w) in RiskText.statusWords.getValue(lang)) {
            if (st == expected) continue
            val stated = Regex("""(?i)$lead\s*(?:is|was|:|-|=)?\s*(?:"|')?${Regex.escape(w)}""").containsMatchIn(t)
            val shouted = lang == AppLanguage.EN && Regex("""\b${w.uppercase()}\b""").containsMatchIn(t)
            if (stated || shouted) return true
        }
        return false
    }

    fun hasDiagnosisWord(t: String, lang: AppLanguage): Boolean {
        var rest = t.lowercase()
        for (n in negations.getValue(lang)) rest = rest.replace(n.lowercase(), " ")
        if (banned.getValue(lang).any { it.lowercase() in rest }) return true
        return dose.containsMatchIn(rest)
    }

    /** First [n] sentences (., !, ?, ।). Keeps Gemma's addition short. */
    fun firstSentences(t: String, n: Int = 3): String {
        val out = StringBuilder()
        var count = 0
        for (ch in t) {
            out.append(ch)
            if (ch == '.' || ch == '!' || ch == '?' || ch == '।') { count++; if (count >= n) break }
        }
        return out.toString().trim()
    }
}
