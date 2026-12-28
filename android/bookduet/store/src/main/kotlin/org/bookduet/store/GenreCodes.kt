package org.bookduet.store

private const val ScienceFiction = "Science fiction"
private const val Fantasy = "Fantasy"
private const val Crime = "Crime"
private const val Detective = "Detective"
private const val Thriller = "Thriller"
private const val Romance = "Romance"
private const val Historical = "Historical fiction"
private const val Contemporary = "Contemporary fiction"
private const val Classics = "Classics"
private const val Children = "Children's books"
private const val Humour = "Humour"
private const val Adventure = "Adventure"
private const val Myths = "Myths and legends"
private const val Science = "Science"
private const val Psychology = "Psychology"
private const val Religion = "Religion"
private const val Business = "Business"
private const val Computing = "Computing"
private const val Reference = "Reference"
private const val Hobbies = "Home and hobbies"
private const val Health = "Health"
private const val Politics = "Politics"
private const val Journalism = "Journalism"
private const val War = "War"

/**
 * What FB2 files call their genres, which is most of what a Russian library has: codes, not names. Beside those of the
 * format there are those that libraries added. The broad genre is always named, so that it finds all its books.
 */
private val Codes: Map<String, List<String>> = buildMap {
    fun all(vararg names: String, codes: String) = codes.split(' ').forEach { put(it, names.toList()) }

    all(ScienceFiction, codes = "sf sf_etc sf_writing foreign_sf nsf")
    all(ScienceFiction, "Action", codes = "sf_action")
    all(ScienceFiction, "Alternate history", codes = "sf_history fantasy_alt_hist popadanec")
    all(ScienceFiction, "Space opera", codes = "sf_space sf_space_opera")
    all(ScienceFiction, "Social science fiction", codes = "sf_social")
    all(ScienceFiction, "Epic", codes = "sf_epic")
    all(ScienceFiction, "Cyberpunk", codes = "sf_cyberpunk sf_cyber_punk")
    all(ScienceFiction, "Steampunk", codes = "sf_stimpank")
    all(ScienceFiction, "Post-apocalyptic", codes = "sf_postapocalyptic")
    all(ScienceFiction, "Technothriller", codes = "sf_technofantasy")
    all(ScienceFiction, Humour, codes = "sf_humor sf_irony")
    all(ScienceFiction, Crime, Detective, codes = "sf_detective")
    all(Fantasy, codes = "sf_fantasy foreign_fantasy russian_fantasy f_fantasy fairy_fantasy dragon_fantasy")
    all(Fantasy, codes = "magician_book")
    all(Fantasy, "Heroic fantasy", codes = "sf_heroic fantasy_fight")
    all(Fantasy, "Urban fantasy", codes = "sf_fantasy_city city_fantasy")
    all(Fantasy, "Historical fantasy", codes = "historical_fantasy")
    all(Fantasy, Humour, codes = "sf_fantasy_irony humor_fantasy")
    all(Fantasy, Romance, codes = "romance_fantasy love_fantasy")
    all(Fantasy, "Fairy tales", codes = "fairy_tale")
    all("Horror", codes = "sf_horror horror_usa gothic_novel")
    all("Horror", "Mystic", codes = "sf_mystic")
    all("Horror", "Vampires", codes = "vampire_book")
    all("Magical realism", codes = "prose_magic")

    all(Crime, Detective, codes = "detective det_cozy foreign_detective")
    all(Crime, Detective, Classics, codes = "det_classic")
    all(Crime, Detective, "Police", codes = "det_police thriller_police")
    all(Crime, Detective, Humour, codes = "det_irony")
    all(Crime, Detective, "Historical detective", codes = "det_history")
    all(Crime, codes = "det_crime")
    all(Crime, "Hard-boiled", codes = "det_hard")
    all(Thriller, codes = "thriller thriller_mystery thriller_medical thriller_techno thriller_legal det_maniac")
    all(Thriller, "Action", codes = "det_action")
    all(Thriller, "Spy stories", codes = "det_espionage")
    all(Thriller, Politics, codes = "det_political")

    all(Romance, codes = "love love_short love_contemporary love_erotica love_hard foreign_love romance_contemporary")
    all(Romance, codes = "romance_series")
    all(Romance, codes = "erotica erotic literature_erotica prose_sentimental")
    all(Romance, "Historical romance", codes = "love_history romance_historical")
    all(Romance, ScienceFiction, codes = "love_sf romance_sf")
    all(Romance, Crime, codes = "love_detective romance_romantic_suspense")

    all(Contemporary, codes = "prose_contemporary prose proce roman russian_contemporary foreign_contemporary")
    all(Contemporary, codes = "narrative")
    all(Contemporary, codes = "foreign_contemporary_lit foreign_prose literature_20 literature_world great_story")
    all(Contemporary, "Counterculture", codes = "prose_counter")
    all(Historical, codes = "prose_history literature_history")
    all(Classics, codes = "prose_classic literature_classics literature_19 foreign_antique")
    all(Classics, "Russian classics", codes = "prose_rus_classic")
    all(Classics, "Soviet classics", codes = "prose_su_classics prose_su_classic literature_su_classics")
    all("War stories", codes = "prose_military")
    all("Short stories", codes = "short_story story foreign_story literature_short")
    all("Essays", codes = "essay")
    all("Letters and diaries", codes = "epistolary_fiction")
    all("Poetry", codes = "poetry lyrics song_poetry vers_libre in_verse literature_poetry")
    all("Plays", codes = "dramaturgy screenplays")
    all(Humour, codes = "humor humor_prose humor_anecdote humor_verse humor_satire entert_humor comedy")
    all("Aphorisms", codes = "aphorisms aphorism_quote")

    all(Adventure, codes = "adventure literature_adv literature_men_advent foreign_adventure")
    all(Adventure, Historical, codes = "adv_history")
    all(Adventure, "Westerns", codes = "adv_western adv_indian literature_western")
    all(Adventure, "Sea stories", codes = "adv_maritime")
    all(Adventure, "Travel", codes = "adv_geo")
    all(Adventure, "Animals and nature", codes = "adv_animal")
    all("Animals and nature", codes = "outdoors_nature_writing outdoors_fauna outdoors_conservation sci_ecology")
    all("Travel", codes = "geo_guides travel travel_spec travel_europe travel_lat_am travel_africa")

    all(Children, codes = "children child_prose child_verse child_education child_animals child_history child_nature")
    all(Children, codes = "child_9")
    all(Children, codes = "foreign_children")
    all(Children, "Fairy tales", codes = "child_tale")
    all(Children, Detective, codes = "child_det")
    all(Children, ScienceFiction, codes = "child_sf")
    all(Children, Adventure, codes = "child_adv")
    all("Young adult", codes = "ya teens_health teens_social")

    all(Myths, codes = "antique antique_myths antique_east antique_european antique_ant antique_russian")

    all("Biography", codes = "nonf_biography biogr_historical biogr_leaders biogr_sports biz_beogr")
    all("History", codes = "sci_history history_russia history_asia history_africa history_america")
    all(War, codes = "nonf_military military_weapon military_history military_special military_arts histor_military")
    all(Journalism, codes = "nonf_publicism foreign_publicism")
    all("Nonfiction", codes = "nonfiction")
    all("Criticism", codes = "nonf_criticism sci_philology")
    all(Politics, codes = "sci_politics nonfiction_politics sci_state dissident")
    all("Law", codes = "sci_juris")
    all("Culture", codes = "sci_culture cine cinema_theatre")
    all("Art", codes = "design architecture_book")
    all("Society", codes = "sci_social_studies sociology_book nonfiction_sociology")
    all("Philosophy", codes = "sci_philosophy")
    all(Psychology, codes = "sci_psychology psy_social psy_theraphy psy_personal psy_generic psy_childs psy_alassic")
    all(Psychology, codes = "foreign_psychology science_psy psy_sex_and_family health_psy")
    all("Self-help", codes = "religion_self")
    all(Religion, codes = "religion religion_rel sci_religion religion_earth religion_paganism foreign_religion")
    all(Religion, "Christianity", codes = "religion_christianity religion_catholicism religion_protestantism")
    all(Religion, "Orthodoxy", codes = "religion_orthodoxy chris_pravoslavie")
    all(Religion, "Buddhism", codes = "religion_budda")
    all(Religion, "Hinduism", codes = "religion_hinduism")
    all(Religion, "Islam", codes = "religion_islam")
    all(Religion, "Judaism", codes = "religion_judaism")
    all("Esoterics", codes = "religion_esoterics religion_occult")

    all(Science, codes = "science sci_popular sci_math sci_chem sci_cosmos sci_geo sci_radio geography_book")
    all(Science, "Physics", codes = "sci_phys")
    all(Science, "Biology", codes = "sci_biology sci_biochem")
    all("Technology", codes = "sci_tech sci_build")
    all("Transport", codes = "sci_transport")
    all("Languages", codes = "sci_linguistic foreign_language")
    all("Textbooks", codes = "sci_textbook sci_pedagogy foreign_edu pedagogy_book")
    all("Medicine", codes = "sci_medicine sci_medicine_alternative")
    all(Computing, codes = "computers comp_programming comp_soft comp_www comp_osnet comp_hard comp_db")
    all(Business, codes = "sci_business popular_business economics marketing accounting stock org_behavior job_hunting")
    all(Business, codes = "small_business banking personal_finance sci_economy foreign_business global_economy")
    all(Business, codes = "real_estate economics_ref biz_management management paper_work industries")

    all(Hobbies, codes = "home home_crafts home_diy home_entertain home_garden home_pets foreign_home")
    all("Cookery", codes = "home_cooking")
    all("Sport", codes = "home_sport sport")
    all(Health, codes = "home_health health_rel health_sex health_women health_men")
    all("Family and relationships", codes = "home_sex family_relations upbringing_book")
    all(Reference, codes = "reference ref_ref ref_encyc ref_guide ref_dict ref_books")
}

/** The broad genres, in English: a book of one has it by this name if its file said it in a code. */
val BroadGenres: Set<String> = Codes.values.map { it.first() }.toSet()

/** A code no list has, a note or the address of who made the file: no reader would take it for a genre. */
private val NoGenre = Regex("[a-z0-9]+(_[a-z0-9]+)+|.*(://|www\\.|@).*|other|e?book|convert|conversion|none")

/** The genres by the names readers know them by, each once. */
internal fun genresIn(names: List<String>): List<String> = names.map { it.trim() }.flatMap { name ->
    Codes[name] ?: listOf(name).filterNot { it.isEmpty() || NoGenre.matches(it) }
}.distinctBy { it.lowercase() }

/** Genres as the tables have them: one on each line. Null when none of [names] is one. */
fun genresText(names: List<String>): String? = genresIn(names).joinToString("\n").ifEmpty { null }

/**
 * What a taste for a code says of the genres it stands for. A liked code is liked in all of them. A refused one counts
 * only for its narrow genre: who never wants space operas may want other science fiction. Where a code has no such
 * name, as for funny science fiction, nothing is left to refuse.
 */
fun Taste.readable(): List<Taste> {
    if (kind != TasteKind.Genre) return listOf(this)
    val names = genresIn(listOf(name))
    val meant = when {
        liked || names.size < 2 -> names
        names == listOf(Crime, Detective) -> listOf(Detective)
        else -> listOf(names.last()).filter { it !in BroadGenres && it != Detective }
    }
    return meant.map { copy(name = it) }
}
