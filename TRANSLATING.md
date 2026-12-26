# Translating uTube

uTube is in English, Spanish and Vietnamese. The texts are in two places:

| What it covers | Where it lives |
|:--|:--|
| Everything built for the phone | `smarttubetv/src/stmobile/res/values-*/strings_mobile.xml` |
| Settings and messages inherited from SmartTube | `common/src/main/res/values-*/strings.xml` |

To add or fix a translation, edit those files and open a pull request. The English originals are in the
`values/` folder beside them.

- Match the words YouTube's own app uses in your language, and keep it short.
- Keep **uTube**, **SmartTube**, **YouTube**, **SponsorBlock**, **DeArrow** and **Return YouTube Dislike**
  as they are.
- Keep placeholders such as `%1$s` and `%2$d` exactly as written; you can move them within the sentence.
  `%%` is a literal percent sign.
- For counts, fill every plural form your language uses.

A new English text gets its Vietnamese (`values-vi/`) and Spanish (`values-es/`) translation in the same
change. Text nobody should translate gets `translatable="false"`. To check a translation:

```bash
./gradlew :smarttubetv:lintStmobileDebug -PtranslationLint
```
