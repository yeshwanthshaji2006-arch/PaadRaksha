# Six-language build review

The picker offers English, Tamil, Hindi, Telugu, Kannada and Malayalam. A choice is saved on this device. Use Settings to switch languages. Text remains available without downloading a voice or a model.

## Coverage and limits

Each new language has 283 translatable Android strings, fixed explanations and action text. Initial drafts used local NLLB-200 distilled 600M translation with manual edits to instructions, warnings, result terms and formatting. The translation tool runs outside the app. No patient material was used for translation. The drafts still need native clinical review and a licensing review before commercial distribution.

Gemma generation stays limited to the three languages with existing output checks. New languages always use fixed explanations. Speech depends on the phone having an appropriate voice. Developer diagnostics, exported technical fields and third-party system dialogs may still use English.

The [standard preview](evidence/language-preview.png) and [larger type preview](evidence/language-large.png) are selected Robolectric examples from the first test run. They do not establish comprehension or coverage on every phone.

## Release checklist

1. Have an independent bilingual clinician compare each instruction, result, warning and action to the English meaning. Check especially negations, left and right toes, silent trials, uncertainty and the difference between a pulse waveform and a manual pulse.
2. Ask a second speaker to explain the actions in their own words. Record unexpected interpretations and correct the wording before patient use.
3. Switch languages and restart. Test scrolling at the largest text size. Verify all three scripts render, the chosen voice is available offline, and missing voices leave readable text.
4. Run the same synthetic scenarios in each locale. Compare underlying status, date and action identifiers. Verify that an incomplete measurement never becomes a reassuring result because of language selection.
5. Record reviewer, version, date, device and remaining concerns. Until reviewed, use these translations for supervised prototype evaluation only.
