package com.zettelium.app.plugin

import android.net.Uri
import app.cash.quickjs.QuickJs

/** Un greffon listé (menu "Greffons") — [displayName] est `Plugin.name` si lisible, sinon [fileName]. */
data class PluginEntry(val uri: Uri, val fileName: String, val displayName: String, val hasOptions: Boolean = false, val needsNewerApp: Boolean = false, val scope: String = SCOPE_NOTE)

/** Champs d'application (`Plugin.scope`) : absent ou inconnu = note ouverte. */
const val SCOPE_GLOBAL = "global"
const val SCOPE_REPOSITORY = "repository"
const val SCOPE_NOTE = "note"
const val SCOPE_SELECTION = "selection"

/** [context] : note ouverte, dépôt sans note, ou hors dépôt. [hasSelection] : texte sélectionné dans la note. */
fun pluginScopeAllows(scope: String, context: String, hasSelection: Boolean = false): Boolean = when (scope) {
    SCOPE_GLOBAL -> true
    SCOPE_REPOSITORY -> context != SCOPE_GLOBAL
    SCOPE_SELECTION -> context == SCOPE_NOTE && hasSelection
    else -> context == SCOPE_NOTE
}

data class PluginInfo(val name: String?, val scope: String, val hasOptions: Boolean)

/** Entrée de la liste : nom (repli : fichier), champ d'application et options lus dans [source]. */
fun pluginEntry(uri: Uri, fileName: String, source: String?, lang: String): PluginEntry {
    val info = source?.let { PluginHost.readInfo(it, lang) }
    return PluginEntry(uri, fileName, info?.name ?: fileName, info?.hasOptions == true, source != null && PluginApi.needsNewerApp(source), info?.scope ?: SCOPE_NOTE)
}

/** Option déclarée par `Plugin.options` : [type] `text`, `longtext`, `bool` ou `choice` ; [default] est
 *  un String (Boolean pour `bool`) ; [choices] = (id, libellé). */
data class PluginOption(val key: String, val label: String, val type: String, val default: Any?, val choices: List<Pair<String, String>>)

/*
 * Contrat d'un greffon Zettelium (voir `~/src/zettelium/zettelium-plugins/CLAUDE.md`) —
 * un script JS assigne un objet global `Plugin` exposant au moins `action`, ex. :
 * ```js
 * var Plugin = {
 *     name: "Majuscules",
 *     description: "Met le texte de la note en majuscules.",
 *     action: function(text) { return text.toUpperCase(); }
 * };
 * ```
 * `action` reçoit aussi la position du curseur (second paramètre, un décalage de caractère
 * dans `text`) — un greffon qui n'en a pas besoin peut l'ignorer (paramètre JS surnuméraire,
 * sans effet). Pour repositionner le curseur après application, le greffon peut inclure UNE
 * FOIS [PLUGIN_CURSOR_MARKER] dans le texte renvoyé, ex. :
 * ```js
 * action: function(text, cursor) {
 *     return text.slice(0, cursor) + "== 2026-08-04 ==\n" + "{{cursor}}" + text.slice(cursor);
 * }
 * ```
 * Contrat v2 : `Plugin.choices` ([{id, label}]) fait demander un choix à l'utilisateur avant
 * l'exécution ; `action(text, cursor, selection, choice)` reçoit le texte sélectionné et l'id
 * choisi, et peut renvoyer `{message: "..."}` ou `{display: {kind: "matrix"|"bars", title,
 * caption, modules: ["0101", ...]}}` au lieu d'un texte de remplacement (voir [PluginOutcome]).
 */

/** Normalisation et résolution de `Plugin.options` (même logique que le web et le desktop). */
private const val OPTIONS_LIB = """
var __normOptions = function (options, lang) {
  var loc = function (v, l) { if (v && typeof v === 'object') { var r = v[l] != null ? v[l] : v.en; if (r == null) { for (var k in v) { r = v[k]; break; } } return r; } return v; };
  var out = [];
  if (!Array.isArray(options)) return out;
  options.forEach(function (o) {
    if (!o || typeof o.key !== 'string' || !o.key) return;
    var type = ['text', 'longtext', 'bool', 'choice'].indexOf(o.type) >= 0 ? o.type : 'text';
    var label = loc(o.label, lang);
    var choices = [];
    if (type === 'choice' && Array.isArray(o.choices)) {
      o.choices.forEach(function (c) {
        if (c == null) return;
        var id = typeof c === 'object' ? c.id : c;
        if (id == null) return;
        var cl = typeof c === 'object' ? loc(c.label, lang) : c;
        choices.push({ id: String(id), label: String(cl == null ? id : cl) });
      });
      if (!choices.length) type = 'text';
    }
    var def = o['default'];
    if (type === 'bool') def = !!def;
    else if (type === 'choice') def = choices.some(function (c) { return c.id === String(def); }) ? String(def) : choices[0].id;
    else def = def == null ? '' : String(def);
    out.push({ key: o.key, label: String(label == null ? o.key : label), type: type, 'default': def, choices: choices });
  });
  return out;
};
var __resolveOptions = function (declared, saved) {
  var out = {};
  declared.forEach(function (o) {
    var v = saved && saved[o.key];
    if (o.type === 'bool') out[o.key] = typeof v === 'boolean' ? v : o['default'];
    else if (o.type === 'choice') out[o.key] = o.choices.some(function (c) { return c.id === v; }) ? v : o['default'];
    else out[o.key] = typeof v === 'string' ? v : o['default'];
  });
  return out;
};
"""

private const val OPTIONS_SCRIPT = """
(function (lang) {
  return JSON.stringify(typeof Plugin !== 'undefined' ? __normOptions(Plugin.options, lang) : []);
})
"""

/**
 * Enveloppe appelée avec (text, cursor, selection, choice, lang, noteName, optionsJson, markup) : normalise le retour de
 * `Plugin.action` en lignes lisibles par [parsePluginOutput]. Dupliquée côté desktop/web.
 */
private const val RUN_SCRIPT = """
(function (text, cursor, selection, choice, lang, noteName, optionsJson, markup) {
  var options = __resolveOptions(__normOptions(Plugin.options, lang), JSON.parse(optionsJson || '{}'));
  var r = Plugin.action(text, cursor, selection, choice, lang, noteName, options, markup);
  var flat = function (s) { return String(s == null ? '' : s).replace(/[\r\n]+/g, ' '); };
  if (typeof r === 'string') return 'T\n' + r;
  if (r && typeof r === 'object') {
    if (typeof r.message === 'string') return 'M\n' + r.message;
    if (typeof r.renameImages === 'string') return 'R\n' + r.renameImages;
    var t = r.timer;
    if (t && typeof t === 'object') {
      var out = 'C\n' + (t.repeat ? '1' : '0') + '\n' + flat(t.title), ph = t.phases || [];
      for (var i = 0; i < ph.length; i++) out += '\n' + Math.round(+ph[i].seconds || 0) + '\t' + flat(ph[i].label).replace(/\t/g, ' ');
      return out;
    }
    var n = r.newNote;
    if (n && typeof n.name === 'string') return 'N\n' + (n.selectStart | 0) + '\n' + flat(n.name);
    var d = r.display;
    if (d && d.kind === 'html' && typeof d.html === 'string') return 'H\n' + flat(d.title) + '\n' + d.html;
    if (d && d.modules && d.modules.length) {
      return 'D\n' + (d.kind === 'bars' ? 'bars' : 'matrix') + '\n' + flat(d.title) + '\n' + flat(d.caption) + '\n' + d.modules.join('\n');
    }
  }
  return null;
})
"""

/** `Plugin.choices` sérialisé en "id<TAB>libellé" par ligne, lu par [parsePluginChoices]. */
private const val CHOICES_SCRIPT = """
(function (lang, optionsJson) {
  var __loc = function (v, l) { if (v && typeof v === 'object') { var r = v[l] != null ? v[l] : v.en; if (r == null) { for (var k in v) { r = v[k]; break; } } return r; } return v; };
  var c = (typeof Plugin !== 'undefined' && Plugin.choices) || [];
  if (typeof Plugin !== 'undefined' && typeof Plugin.choicesFor === 'function') {
    try {
      var f = Plugin.choicesFor(__resolveOptions(__normOptions(Plugin.options, lang), JSON.parse(optionsJson || '{}')));
      if (Array.isArray(f) && f.length) c = f;
    } catch (e) {}
  }
  var flat = function (s) { return String(s).replace(/[\t\r\n]+/g, ' '); };
  var out = [];
  for (var i = 0; i < c.length; i++) {
    if (c[i] && c[i].id != null) out.push(flat(c[i].id) + '\t' + flat(__loc(c[i].label, lang) == null ? c[i].id : __loc(c[i].label, lang)));
  }
  return out.join('\n');
})
"""

/** `Plugin.name` (chaîne ou `{en, fr}`) dans la langue demandée. */
private const val NAME_SCRIPT = """
(function (lang) {
  var __loc = function (v, l) { if (v && typeof v === 'object') { var r = v[l] != null ? v[l] : v.en; if (r == null) { for (var k in v) { r = v[k]; break; } } return r; } return v; };
  var n = typeof Plugin !== 'undefined' ? __loc(Plugin.name, lang) : null;
  return typeof n === 'string' ? n : null;
})
"""

/** Nom, champ d'application et présence d'options, en une seule évaluation du greffon. */
private const val INFO_SCRIPT = """
(function (lang) {
  var __loc = function (v, l) { if (v && typeof v === 'object') { var r = v[l] != null ? v[l] : v.en; if (r == null) { for (var k in v) { r = v[k]; break; } } return r; } return v; };
  if (typeof Plugin === 'undefined') return '';
  var n = __loc(Plugin.name, lang);
  var s = ['global', 'repository', 'selection'].indexOf(Plugin.scope) >= 0 ? Plugin.scope : 'note';
  var o = __normOptions(Plugin.options, lang).length ? 'y' : 'n';
  return s + '\n' + o + '\n' + (typeof n === 'string' ? n : '');
})
"""

private val DESCRIPTION_SCRIPT = NAME_SCRIPT.replace("Plugin.name", "Plugin.description")

/** Point d'entrée JS (`__zHost.run`, voir [RUN_SCRIPT]) vu comme une interface Kotlin. */
private interface PluginRunner {
    fun run(text: String, cursor: Int, selection: String, choice: String, lang: String, noteName: String, optionsJson: String, markup: String): String?
}

/**
 * Exécute un greffon JS dans un moteur QuickJS isolé — une instance neuve par appel, jamais
 * réutilisée entre deux exécutions (v1 : pas de mémoire persistante d'un appel à l'autre, pas
 * de bibliothèque hôte exposée au script au-delà de ce que QuickJS fournit nativement — donc
 * sans `document`/réseau/accès fichier, contrairement à un greffon web qui tournerait dans un
 * Worker avec `fetch()` disponible par défaut, voir la note de portée dans le CLAUDE.md des
 * greffons).
 *
 * `app.cash.quickjs:quickjs-android:0.9.2` (pas `io.github.dokar3:quickjs-kt`, plus récent
 * mais exige `compileSdk 36` — ce projet est encore sur 35 ; à reconsidérer si ce bump est
 * fait pour d'autres raisons) : bibliothèque figée (le dépôt d'origine a évolué vers Zipline,
 * un système différent orienté Kotlin/JS compilé), mais l'API simple `evaluate`/`get` suffit
 * exactement au besoin ici (exécuter un court script JS écrit à la main, pas du Kotlin/JS
 * compilé).
 */
object PluginHost {
    /**
     * `null` si le greffon a levé une exception JS, si `Plugin`/`Plugin.action` est absent, si son
     * résultat est inexploitable ou si le moteur QuickJS n'a pas pu être créé - jamais d'exception
     * propagée à l'appelant. [selection] = texte sélectionné (`""` si aucun), [choice] = id choisi
     * parmi `Plugin.choices` (`""` si le greffon n'en déclare pas), [markup] =
     * balisage de l'éditeur (`txt2tags`, `markdown` ou `custom`), 8e paramètre d'`action`.
     */
    fun runAction(source: String, text: String, cursor: Int, selection: String = "", choice: String = "", lang: String = "en", noteName: String = "", options: Map<String, Any?> = emptyMap(), markup: String = "txt2tags"): PluginOutcome? {
        if (PluginApi.needsNewerApp(source)) return PluginOutcome.NeedsNewerApp
        return try {
            QuickJs.create().use { engine ->
                engine.evaluate(source)
                engine.evaluate(OPTIONS_LIB)
                engine.evaluate("var __zHost = { run: $RUN_SCRIPT };")
                val runner = engine.get("__zHost", PluginRunner::class.java)
                val optionsJson = org.json.JSONObject().also { o -> options.forEach { (k, v) -> o.put(k, v) } }.toString()
                parsePluginOutput(runner.run(text, cursor, selection, choice, lang, noteName, optionsJson, markup))
            }
        } catch (e: Exception) {
            null
        }
    }

    /** `Plugin.choices`, ou `Plugin.choicesFor(options)` s'il existe, lus sans exécuter `action`. */
    fun readChoices(source: String, lang: String = "en", options: Map<String, Any?> = emptyMap()): List<PluginChoice> {
        return try {
            QuickJs.create().use { engine ->
                engine.evaluate(source)
                engine.evaluate(OPTIONS_LIB)
                val json = org.json.JSONObject().also { o -> options.forEach { (k, v) -> o.put(k, v) } }.toString()
                parsePluginChoices(engine.evaluate("($CHOICES_SCRIPT)(\"${safeLang(lang)}\", ${org.json.JSONObject.quote(json)})") as? String)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** `Plugin.options` normalisées (vide si absentes ou invalides), lues sans exécuter `action`. */
    fun readOptions(source: String, lang: String = "en"): List<PluginOption> {
        return try {
            QuickJs.create().use { engine ->
                engine.evaluate(source)
                engine.evaluate(OPTIONS_LIB)
                val raw = engine.evaluate("($OPTIONS_SCRIPT)(\"${safeLang(lang)}\")") as? String ?: return emptyList()
                val array = org.json.JSONArray(raw)
                (0 until array.length()).mapNotNull { i ->
                    val o = array.optJSONObject(i) ?: return@mapNotNull null
                    val choices = o.optJSONArray("choices")?.let { c ->
                        (0 until c.length()).mapNotNull { j -> c.optJSONObject(j)?.let { it.optString("id") to it.optString("label") } }
                    }.orEmpty()
                    PluginOption(o.optString("key"), o.optString("label"), o.optString("type", "text"), o.opt("default"), choices)
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Ce que la liste des greffons affiche ; greffon illisible : valeurs par défaut. */
    fun readInfo(source: String, lang: String = "en"): PluginInfo {
        val unreadable = PluginInfo(null, SCOPE_NOTE, false)
        return try {
            QuickJs.create().use { engine ->
                engine.evaluate(source)
                engine.evaluate(OPTIONS_LIB)
                val parts = (engine.evaluate("($INFO_SCRIPT)(\"${safeLang(lang)}\")") as? String)?.split('\n', limit = 3)
                if (parts == null || parts.size < 3) unreadable
                else PluginInfo(parts[2].trim().ifBlank { null }, parts[0], parts[1] == "y")
            }
        } catch (e: Exception) {
            unreadable
        }
    }

    /** `Plugin.name`, pour l'afficher dans le menu "Greffons" à la place du nom de fichier — `null` si absent/invalide. */
    fun readName(source: String, lang: String = "en"): String? = readText(source, NAME_SCRIPT, lang)

    /** `Plugin.description`, affichée par la recherche en ligne. */
    fun readDescription(source: String, lang: String = "en"): String? = readText(source, DESCRIPTION_SCRIPT, lang)

    private fun readText(source: String, script: String, lang: String): String? {
        return try {
            QuickJs.create().use { engine ->
                engine.evaluate(source)
                (engine.evaluate("($script)(\"${safeLang(lang)}\")") as? String)?.trim()?.ifBlank { null }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** `Plugin.clipboardFallback === true` : l'hôte remplace une sélection vide par le presse-papiers. */
    fun usesClipboard(source: String): Boolean {
        return try {
            QuickJs.create().use { engine ->
                engine.evaluate(source)
                engine.evaluate("(typeof Plugin !== 'undefined' && Plugin.clipboardFallback === true) ? 'y' : 'n'") as? String == "y"
            }
        } catch (e: Exception) {
            false
        }
    }

    /** Code de langue réduit à des lettres, avant interpolation dans un script JS. */
    private fun safeLang(lang: String): String = lang.filter { it in 'a'..'z' }.ifEmpty { "en" }
}
