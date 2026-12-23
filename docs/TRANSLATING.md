# Translating ShadeTube for Android

English is the default language. The app also ships with: 
  - [Spanish](../app/src/main/res/values-es/)
  - [French](../app/src/main/res/values-fr/)
  - [Turkish](../app/src/main/res/values-tr/)
  - [Italian](../app/src/main/res/values-it/)
  - [Brazilian Portuguese](../app/src/main/res/values-pt-rBR/)
  - [German](../app/src/main/res/values-de/)
  - [Russian](../app/src/main/res/values-ru/)

For Brazilian Portuguese, use `pt-BR` in the language picker and locale configuration.
Android resource directories use the regional qualifier `values-pt-rBR`.

## Improve an existing translation

1. Find the English text in [values/](../app/src/main/res/values/). Search
   `strings*.xml` for labels and messages or `plurals*.xml` for counts.
2. Search the target language folder for the resource's `name`. File names
   can differ across languages. For example, Spanish groups plural resources
   in [plurals.xml](../app/src/main/res/values-es/plurals.xml).
3. Edit the existing entry or add the missing key inside `<resources>`.
   Leave untranslated entries out so Android can fall back to English.

Keep resource names, formatting tags, line breaks and numbered placeholders
such as `%1$s` and `%2$d`. You can reorder placeholders to fit the sentence.
Escape XML characters such as `&amp;` for an ampersand and use `\'` for a literal
apostrophe. Skip entries marked `translatable="false"`.

For plurals, include `other` and the quantity forms your language uses.
For example, a German translation of the radio station count would look like this.

```xml
<plurals name="broadcast_radio_station_count">
    <item quantity="one">%1$s Radiosender</item>
    <item quantity="other">%1$s Radiosender</item>
</plurals>
```

## Add a new language

Using German as an example, make these changes so the language appears in
both ShadeTube and Android settings.

1. Create `app/src/main/res/values-de/` and add translated XML resources
   using the English keys. Save the files as UTF-8.
2. Add `<locale android:name="de" />` inside `<locale-config>` in
   [locales_config.xml](../app/src/main/res/xml/locales_config.xml).
3. Add the language's native name to
   [strings_languages.xml](../app/src/main/res/values/strings_languages.xml)
   as `<string name="settings_language_de" translatable="false">Deutsch</string>`.
4. In [AppearanceSection.kt](../app/src/main/java/com/app/shadetube/ui/settings/AppearanceSection.kt),
   append `"de"` to `LANGUAGES` and `stringResource(R.string.settings_language_de)`
   to `languageLabels`. Keep both lists in the same order. The first entry
   follows the system language.

## Check the translation

From the repository root, run `.\dev.ps1 build` and `.\dev.ps1 lint`.
With a device or emulator connected, run `.\dev.ps1 deploy`.

- Select **Settings → Appearance → Language** and reopen the app to check
  that your choice persists. On Android 13 and later, also check the system's
  app language picker.
- Check long labels on a narrow screen, counts such as 0, 1 and 2, and
  messages that insert a name or number. Switch back to the system language.
- In your [pull request](../CONTRIBUTING.md#prepare-a-pull-request), mention
  the language, screens checked and any untranslated sections.
