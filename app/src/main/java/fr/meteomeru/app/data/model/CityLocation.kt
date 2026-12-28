package fr.meteomeru.app.data.model

import androidx.compose.runtime.Immutable
import fr.meteomeru.app.util.AppStrings

/**
 * Model representing a city or geolocation point in the weather app.
 */
@Immutable
data class CityLocation(
    val id: String,
    val name: String,
    val postalCode: String = "",
    val department: String = "",
    val region: String = "",
    val latitude: Double,
    val longitude: Double,
    val isGps: Boolean = false,
    val isDefault: Boolean = false,
    val countryCode: String = ""
) {
    fun localizedDisplayName(): String = when {
        isGps && (name == "Ma position" || name == "My location") ->
            AppStrings.tr("Ma position", "My location")
        AppStrings.isEn -> EN_CITY_NAMES[name] ?: name
        else -> name
    }

    fun localizedDepartment(): String = when {
        isGps && (department == "Position actuelle" || department == "Current location") ->
            AppStrings.tr("Position actuelle", "Current location")
        isGps && (department == "Position GPS" || department == "GPS Location") ->
            AppStrings.tr("Position GPS", "GPS Location")
        AppStrings.isEn -> EN_DEPARTMENT_NAMES[department] ?: department
        else -> department
    }

    fun localizedRegion(): String = when {
        isGps && (region == "En direct" || region == "Live") ->
            AppStrings.tr("En direct", "Live")
        region == "En direct" || region == "Live" ->
            AppStrings.tr("En direct", "Live")
        AppStrings.isEn -> EN_REGION_NAMES[region] ?: region
        else -> region
    }

    companion object {
        private val EN_CITY_NAMES = mapOf(
            "Londres" to "London",
            "Bruxelles" to "Brussels",
            "Genève" to "Geneva",
            "Barcelone" to "Barcelona",
            "Lisbonne" to "Lisbon",
            "Tanger" to "Tangier",
            "Alger" to "Algiers",
            "Montréal" to "Montreal",
            "Dubaï" to "Dubai",
            "Atlantide 🧜‍♂️" to "Atlantis 🧜‍♂️",
            "Poudlard ⚡" to "Hogwarts ⚡",
            "Village du Père Noël 🎅" to "Santa's Village 🎅",
            "Méru An 3000 🚀" to "Méru Year 3000 🚀"
        )

        private val FR_CITY_NAMES_FROM_EN: Map<String, String> by lazy {
            EN_CITY_NAMES.entries.associate { (fr, en) -> en to fr }
        }

        /**
         * Relocalizes a persisted city display name (snapshot/widget/QS tile) dynamically
         * when switching between French and English without waiting for a network fetch.
         */
        internal fun localizedNameFromRaw(rawName: String, isEn: Boolean = AppStrings.isEn): String {
            val trimmed = rawName.trim()
            return when {
                trimmed.equals("Ma position", ignoreCase = true) || trimmed.equals("My location", ignoreCase = true) ->
                    if (isEn) "My location" else "Ma position"
                trimmed.equals("Position GPS", ignoreCase = true) || trimmed.equals("GPS Location", ignoreCase = true) ->
                    if (isEn) "GPS Location" else "Position GPS"
                isEn -> EN_CITY_NAMES[trimmed] ?: rawName
                else -> FR_CITY_NAMES_FROM_EN[trimmed] ?: rawName
            }
        }

        private val EN_DEPARTMENT_NAMES = mapOf(
            "Royaume-Uni" to "United Kingdom",
            "Belgique" to "Belgium",
            "Suisse" to "Switzerland",
            "Principauté de Monaco" to "Principality of Monaco",
            "Espagne" to "Spain",
            "Italie" to "Italy",
            "Allemagne" to "Germany",
            "Pays-Bas" to "Netherlands",
            "Portugal" to "Portugal",
            "Maroc" to "Morocco",
            "Algérie" to "Algeria",
            "Tunisie" to "Tunisia",
            "Sénégal" to "Senegal",
            "Côte d'Ivoire" to "Ivory Coast",
            "Québec • Canada" to "Quebec • Canada",
            "États-Unis" to "United States",
            "Émirats Arabes Unis" to "United Arab Emirates",
            "Japon" to "Japan",
            "Cité Mythique" to "Mythic City",
            "Écosse Magique" to "Magical Scotland",
            "Laponie Polaire" to "Polar Lapland",
            "Dôme Climatique" to "Climate Dome",
            "La Réunion (974)" to "Réunion (974)"
        )

        private val EN_REGION_NAMES = mapOf(
            "Outre-Mer" to "Overseas France",
            "Afrique du Nord" to "North Africa",
            "Afrique de l'Ouest" to "West Africa",
            "Amérique du Nord" to "North America",
            "Moyen-Orient" to "Middle East",
            "Asie" to "Asia",
            "Océan Perdu" to "Lost Ocean",
            "Royaume-Uni" to "United Kingdom",
            "Finlande" to "Finland",
            "Hauts-de-France du Futur" to "Future Hauts-de-France"
        )
        val MERU = CityLocation(
            id = "city_meru",
            name = "Méru",
            postalCode = "60110",
            department = "Oise (60)",
            region = "Hauts-de-France",
            latitude = 49.2372,
            longitude = 2.1350,
            isGps = false,
            isDefault = true,
            countryCode = "FR"
        )

        val GPS_LOCATION = CityLocation(
            id = "city_gps",
            name = "Ma position",
            postalCode = "GPS",
            department = "Position actuelle",
            region = "En direct",
            latitude = 49.2372,
            longitude = 2.1350,
            isGps = true,
            isDefault = false,
            countryCode = ""
        )

        val DEFAULT_PRESETS = listOf(
            GPS_LOCATION,
            MERU,
            CityLocation(
                id = "city_beauvais",
                name = "Beauvais",
                postalCode = "60000",
                department = "Oise (60)",
                region = "Hauts-de-France",
                latitude = 49.4333,
                longitude = 2.0833,
                countryCode = "FR"
            ),
            CityLocation(
                id = "city_chantilly",
                name = "Chantilly",
                postalCode = "60500",
                department = "Oise (60)",
                region = "Hauts-de-France",
                latitude = 49.1944,
                longitude = 2.4706,
                countryCode = "FR"
            ),
            CityLocation(
                id = "city_compiegne",
                name = "Compiègne",
                postalCode = "60200",
                department = "Oise (60)",
                region = "Hauts-de-France",
                latitude = 49.4179,
                longitude = 2.8261,
                countryCode = "FR"
            ),
            CityLocation(
                id = "city_paris",
                name = "Paris",
                postalCode = "75000",
                department = "Paris (75)",
                region = "Île-de-France",
                latitude = 48.8566,
                longitude = 2.3522,
                countryCode = "FR"
            )
        )

        val POPULAR_FRENCH_CITIES: List<CityLocation> by lazy {
            listOf(
                MERU,
            // Oise (60) & Bassin de Méru / Vexin-Thelle
            CityLocation("pop_beauvais", "Beauvais", "60000", "Oise (60)", "Hauts-de-France", 49.4333, 2.0833, countryCode = "FR"),
            CityLocation("pop_chantilly", "Chantilly", "60500", "Oise (60)", "Hauts-de-France", 49.1944, 2.4706, countryCode = "FR"),
            CityLocation("pop_compiegne", "Compiègne", "60200", "Oise (60)", "Hauts-de-France", 49.4179, 2.8261, countryCode = "FR"),
            CityLocation("pop_creil", "Creil", "60100", "Oise (60)", "Hauts-de-France", 49.2583, 2.4833, countryCode = "FR"),
            CityLocation("pop_senlis", "Senlis", "60300", "Oise (60)", "Hauts-de-France", 49.2072, 2.5878, countryCode = "FR"),
            CityLocation("pop_chambly", "Chambly", "60230", "Oise (60)", "Hauts-de-France", 49.1656, 2.2406, countryCode = "FR"),
            CityLocation("pop_bornel", "Bornel", "60540", "Oise (60)", "Hauts-de-France", 49.1983, 2.2092, countryCode = "FR"),
            CityLocation("pop_amblainville", "Amblainville", "60110", "Oise (60)", "Hauts-de-France", 49.2031, 2.1219, countryCode = "FR"),
            CityLocation("pop_andeville", "Andeville", "60570", "Oise (60)", "Hauts-de-France", 49.2592, 2.1642, countryCode = "FR"),
            CityLocation("pop_noailles", "Noailles", "60430", "Oise (60)", "Hauts-de-France", 49.3278, 2.1992, countryCode = "FR"),
            CityLocation("pop_chaumont_vexin", "Chaumont-en-Vexin", "60240", "Oise (60)", "Hauts-de-France", 49.2678, 1.8892, countryCode = "FR"),
            CityLocation("pop_clermont", "Clermont", "60600", "Oise (60)", "Hauts-de-France", 49.3789, 2.4125, countryCode = "FR"),
            CityLocation("pop_gouvieux", "Gouvieux", "60270", "Oise (60)", "Hauts-de-France", 49.1881, 2.4161, countryCode = "FR"),
            CityLocation("pop_nogent_oise", "Nogent-sur-Oise", "60180", "Oise (60)", "Hauts-de-France", 49.2747, 2.4675, countryCode = "FR"),
            CityLocation("pop_noyon", "Noyon", "60400", "Oise (60)", "Hauts-de-France", 49.5811, 3.0003, countryCode = "FR"),
            // Île-de-France & Val-d'Oise (95)
            CityLocation("pop_paris", "Paris", "75000", "Paris (75)", "Île-de-France", 48.8566, 2.3522, countryCode = "FR"),
            CityLocation("pop_cergy", "Cergy-Pontoise", "95000", "Val-d'Oise (95)", "Île-de-France", 49.0361, 2.0631, countryCode = "FR"),
            CityLocation("pop_isle_adam", "L'Isle-Adam", "95290", "Val-d'Oise (95)", "Île-de-France", 49.1114, 2.2225, countryCode = "FR"),
            CityLocation("pop_persan", "Persan", "95340", "Val-d'Oise (95)", "Île-de-France", 49.1539, 2.2711, countryCode = "FR"),
            CityLocation("pop_argenteuil", "Argenteuil", "95100", "Val-d'Oise (95)", "Île-de-France", 48.9472, 2.2467, countryCode = "FR"),
            CityLocation("pop_versailles", "Versailles", "78000", "Yvelines (78)", "Île-de-France", 48.8049, 2.1204, countryCode = "FR"),
            CityLocation("pop_saint_denis", "Saint-Denis", "93200", "Seine-Saint-Denis (93)", "Île-de-France", 48.9362, 2.3574, countryCode = "FR"),
            CityLocation("pop_boulogne", "Boulogne-Billancourt", "92100", "Hauts-de-Seine (92)", "Île-de-France", 48.8397, 2.2399, countryCode = "FR"),
            CityLocation("pop_nanterre", "Nanterre", "92000", "Hauts-de-Seine (92)", "Île-de-France", 48.8924, 2.2071, countryCode = "FR"),
            CityLocation("pop_creteil", "Créteil", "94000", "Val-de-Marne (94)", "Île-de-France", 48.7904, 2.4556, countryCode = "FR"),
            // Grandes métropoles & Villes de France
            CityLocation("pop_amiens", "Amiens", "80000", "Somme (80)", "Hauts-de-France", 49.8942, 2.2957, countryCode = "FR"),
            CityLocation("pop_lille", "Lille", "59000", "Nord (59)", "Hauts-de-France", 50.6292, 3.0573, countryCode = "FR"),
            CityLocation("pop_calais", "Calais", "62100", "Pas-de-Calais (62)", "Hauts-de-France", 50.9513, 1.8587, countryCode = "FR"),
            CityLocation("pop_arras", "Arras", "62000", "Pas-de-Calais (62)", "Hauts-de-France", 50.2910, 2.7775, countryCode = "FR"),
            CityLocation("pop_rouen", "Rouen", "76000", "Seine-Maritime (76)", "Normandie", 49.4432, 1.0999, countryCode = "FR"),
            CityLocation("pop_gisors", "Gisors", "27140", "Eure (27)", "Normandie", 49.2808, 1.7764, countryCode = "FR"),
            CityLocation("pop_lehavre", "Le Havre", "76600", "Seine-Maritime (76)", "Normandie", 49.4944, 0.1079, countryCode = "FR"),
            CityLocation("pop_caen", "Caen", "14000", "Calvados (14)", "Normandie", 49.1829, -0.3707, countryCode = "FR"),
            CityLocation("pop_lyon", "Lyon", "69000", "Rhône (69)", "Auvergne-Rhône-Alpes", 45.7640, 4.8357, countryCode = "FR"),
            CityLocation("pop_marseille", "Marseille", "13000", "Bouches-du-Rhône (13)", "Provence-Alpes-Côte d'Azur", 43.2965, 5.3698, countryCode = "FR"),
            CityLocation("pop_toulouse", "Toulouse", "31000", "Haute-Garonne (31)", "Occitanie", 43.6047, 1.4442, countryCode = "FR"),
            CityLocation("pop_bordeaux", "Bordeaux", "33000", "Gironde (33)", "Nouvelle-Aquitaine", 44.8378, -0.5792, countryCode = "FR"),
            CityLocation("pop_nice", "Nice", "06000", "Alpes-Maritimes (06)", "Provence-Alpes-Côte d'Azur", 43.7102, 7.2620, countryCode = "FR"),
            CityLocation("pop_nantes", "Nantes", "44000", "Loire-Atlantique (44)", "Pays de la Loire", 47.2184, -1.5536, countryCode = "FR"),
            CityLocation("pop_strasbourg", "Strasbourg", "67000", "Bas-Rhin (67)", "Grand Est", 48.5734, 7.7521, countryCode = "FR"),
            CityLocation("pop_montpellier", "Montpellier", "34000", "Hérault (34)", "Occitanie", 43.6108, 3.8767, countryCode = "FR"),
            CityLocation("pop_rennes", "Rennes", "35000", "Ille-et-Vilaine (35)", "Bretagne", 48.1173, -1.6778, countryCode = "FR"),
            CityLocation("pop_reims", "Reims", "51100", "Marne (51)", "Grand Est", 49.2583, 4.0317, countryCode = "FR"),
            CityLocation("pop_toulon", "Toulon", "83000", "Var (83)", "Provence-Alpes-Côte d'Azur", 43.1242, 5.9280, countryCode = "FR"),
            CityLocation("pop_grenoble", "Grenoble", "38000", "Isère (38)", "Auvergne-Rhône-Alpes", 45.1885, 5.7245, countryCode = "FR"),
            CityLocation("pop_dijon", "Dijon", "21000", "Côte-d'Or (21)", "Bourgogne-Franche-Comté", 47.3220, 5.0415, countryCode = "FR"),
            CityLocation("pop_angers", "Angers", "49000", "Maine-et-Loire (49)", "Pays de la Loire", 47.4784, -0.5632, countryCode = "FR"),
            CityLocation("pop_nimes", "Nîmes", "30000", "Gard (30)", "Occitanie", 43.8367, 4.3601, countryCode = "FR"),
            CityLocation("pop_clermont_fd", "Clermont-Ferrand", "63000", "Puy-de-Dôme (63)", "Auvergne-Rhône-Alpes", 45.7772, 3.0870, countryCode = "FR"),
            CityLocation("pop_tours", "Tours", "37000", "Indre-et-Loire (37)", "Centre-Val de Loire", 47.3941, 0.6848, countryCode = "FR"),
            CityLocation("pop_orleans", "Orléans", "45000", "Loiret (45)", "Centre-Val de Loire", 47.9029, 1.9093, countryCode = "FR"),
            CityLocation("pop_brest", "Brest", "29200", "Finistère (29)", "Bretagne", 48.3904, -4.4861, countryCode = "FR"),
            CityLocation("pop_annecy", "Annecy", "74000", "Haute-Savoie (74)", "Auvergne-Rhône-Alpes", 45.8992, 6.1294, countryCode = "FR"),
            CityLocation("pop_perpignan", "Perpignan", "66000", "Pyrénées-Orientales (66)", "Occitanie", 42.6887, 2.8948, countryCode = "FR"),
            CityLocation("pop_metz", "Metz", "57000", "Moselle (57)", "Grand Est", 49.1193, 6.1757, countryCode = "FR"),
            CityLocation("pop_nancy", "Nancy", "54000", "Meurthe-et-Moselle (54)", "Grand Est", 48.6921, 6.1844, countryCode = "FR"),
            CityLocation("pop_besancon", "Besançon", "25000", "Doubs (25)", "Bourgogne-Franche-Comté", 47.2378, 6.0241, countryCode = "FR"),
            CityLocation("pop_larochelle", "La Rochelle", "17000", "Charente-Maritime (17)", "Nouvelle-Aquitaine", 46.1603, -1.1511, countryCode = "FR"),
            CityLocation("pop_biarritz", "Biarritz", "64200", "Pyrénées-Atlantiques (64)", "Nouvelle-Aquitaine", 43.4832, -1.5586, countryCode = "FR"),
            CityLocation("pop_avignon", "Avignon", "84000", "Vaucluse (84)", "Provence-Alpes-Côte d'Azur", 43.9493, 4.8055, countryCode = "FR"),
            CityLocation("pop_ajaccio", "Ajaccio", "20000", "Corse-du-Sud (2A)", "Corse", 41.9192, 8.7386, countryCode = "FR"),
            CityLocation("pop_bastia", "Bastia", "20200", "Haute-Corse (2B)", "Corse", 42.6973, 9.4509, countryCode = "FR"),
            CityLocation("pop_poitiers", "Poitiers", "86000", "Vienne (86)", "Nouvelle-Aquitaine", 46.5802, 0.3404, countryCode = "FR"),
            CityLocation("pop_limoges", "Limoges", "87000", "Haute-Vienne (87)", "Nouvelle-Aquitaine", 45.8336, 1.2611, countryCode = "FR"),
            CityLocation("pop_pau", "Pau", "64000", "Pyrénées-Atlantiques (64)", "Nouvelle-Aquitaine", 43.2951, -0.3708, countryCode = "FR"),
            CityLocation("pop_bayonne", "Bayonne", "64100", "Pyrénées-Atlantiques (64)", "Nouvelle-Aquitaine", 43.4929, -1.4748, countryCode = "FR"),
            CityLocation("pop_valence", "Valence", "26000", "Drôme (26)", "Auvergne-Rhône-Alpes", 44.9334, 4.8924, countryCode = "FR"),
            CityLocation("pop_chambery", "Chambéry", "73000", "Savoie (73)", "Auvergne-Rhône-Alpes", 45.5646, 5.9178, countryCode = "FR"),
            CityLocation("pop_chamonix", "Chamonix-Mont-Blanc", "74400", "Haute-Savoie (74)", "Auvergne-Rhône-Alpes", 45.9237, 6.8694, countryCode = "FR"),
            CityLocation("pop_saint_etienne", "Saint-Étienne", "42000", "Loire (42)", "Auvergne-Rhône-Alpes", 45.4397, 4.3872, countryCode = "FR"),
            CityLocation("pop_lemans", "Le Mans", "72000", "Sarthe (72)", "Pays de la Loire", 48.0061, 0.1996, countryCode = "FR"),
            CityLocation("pop_saint_malo", "Saint-Malo", "35400", "Ille-et-Vilaine (35)", "Bretagne", 48.6493, -2.0257, countryCode = "FR"),
            CityLocation("pop_quimper", "Quimper", "29000", "Finistère (29)", "Bretagne", 47.9960, -4.1024, countryCode = "FR"),
            CityLocation("pop_lorient", "Lorient", "56100", "Morbihan (56)", "Bretagne", 47.7482, -3.3702, countryCode = "FR"),
            CityLocation("pop_vannes", "Vannes", "56000", "Morbihan (56)", "Bretagne", 47.6582, -2.7608, countryCode = "FR"),
            CityLocation("pop_saint_brieuc", "Saint-Brieuc", "22000", "Côtes-d'Armor (22)", "Bretagne", 48.5141, -2.7658, countryCode = "FR"),
            CityLocation("pop_cherbourg", "Cherbourg-en-Cotentin", "50100", "Manche (50)", "Normandie", 49.6337, -1.6221, countryCode = "FR"),
            CityLocation("pop_deauville", "Deauville", "14800", "Calvados (14)", "Normandie", 49.3585, 0.0751, countryCode = "FR"),
            CityLocation("pop_evreux", "Évreux", "27000", "Eure (27)", "Normandie", 49.0270, 1.1508, countryCode = "FR"),
            CityLocation("pop_chartres", "Chartres", "28000", "Eure-et-Loir (28)", "Centre-Val de Loire", 48.4439, 1.4890, countryCode = "FR"),
            CityLocation("pop_blois", "Blois", "41000", "Loir-et-Cher (41)", "Centre-Val de Loire", 47.5861, 1.3359, countryCode = "FR"),
            CityLocation("pop_bourges", "Bourges", "18000", "Cher (18)", "Centre-Val de Loire", 47.0810, 2.3988, countryCode = "FR"),
            CityLocation("pop_troyes", "Troyes", "10000", "Aube (10)", "Grand Est", 48.2973, 4.0744, countryCode = "FR"),
            CityLocation("pop_mulhouse", "Mulhouse", "68100", "Haut-Rhin (68)", "Grand Est", 47.7508, 7.3359, countryCode = "FR"),
            CityLocation("pop_colmar", "Colmar", "68000", "Haut-Rhin (68)", "Grand Est", 48.0794, 7.3585, countryCode = "FR"),
            CityLocation("pop_cannes", "Cannes", "06400", "Alpes-Maritimes (06)", "Provence-Alpes-Côte d'Azur", 43.5528, 7.0174, countryCode = "FR"),
            CityLocation("pop_antibes", "Antibes", "06600", "Alpes-Maritimes (06)", "Provence-Alpes-Côte d'Azur", 43.5804, 7.1251, countryCode = "FR"),
            CityLocation("pop_aix", "Aix-en-Provence", "13100", "Bouches-du-Rhône (13)", "Provence-Alpes-Côte d'Azur", 43.5297, 5.4474, countryCode = "FR"),
            CityLocation("pop_beziers", "Béziers", "34500", "Hérault (34)", "Occitanie", 43.3442, 3.2158, countryCode = "FR"),
            CityLocation("pop_carcassonne", "Carcassonne", "11000", "Aude (11)", "Occitanie", 43.2130, 2.3491, countryCode = "FR"),
            CityLocation("pop_tarbes", "Tarbes", "65000", "Hautes-Pyrénées (65)", "Occitanie", 43.2329, 0.0781, countryCode = "FR"),
            CityLocation("pop_dunkerque", "Dunkerque", "59140", "Nord (59)", "Hauts-de-France", 51.0344, 2.3768, countryCode = "FR"),
            CityLocation("pop_valenciennes", "Valenciennes", "59300", "Nord (59)", "Hauts-de-France", 50.3571, 3.5183, countryCode = "FR"),
            CityLocation("pop_roubaix", "Roubaix", "59100", "Nord (59)", "Hauts-de-France", 50.6942, 3.1746, countryCode = "FR"),
            CityLocation("pop_tourcoing", "Tourcoing", "59200", "Nord (59)", "Hauts-de-France", 50.7239, 3.1612, countryCode = "FR"),
            CityLocation("pop_saint_quentin", "Saint-Quentin", "02100", "Aisne (02)", "Hauts-de-France", 49.8485, 3.2876, countryCode = "FR"),
            CityLocation("pop_laon", "Laon", "02000", "Aisne (02)", "Hauts-de-France", 49.5641, 3.6198, countryCode = "FR"),
            CityLocation("pop_soissons", "Soissons", "02200", "Aisne (02)", "Hauts-de-France", 49.3817, 3.3236, countryCode = "FR"),
            CityLocation("pop_meaux", "Meaux", "77100", "Seine-et-Marne (77)", "Île-de-France", 48.9603, 2.8784, countryCode = "FR"),
            CityLocation("pop_melun", "Melun", "77000", "Seine-et-Marne (77)", "Île-de-France", 48.5396, 2.6608, countryCode = "FR"),
            CityLocation("pop_evry", "Évry-Courcouronnes", "91000", "Essonne (91)", "Île-de-France", 48.6298, 2.4418, countryCode = "FR"),
            CityLocation("pop_montreuil", "Montreuil", "93100", "Seine-Saint-Denis (93)", "Île-de-France", 48.8638, 2.4485, countryCode = "FR"),
            CityLocation("pop_saint_denis_reunion", "Saint-Denis (La Réunion)", "97400", "La Réunion (974)", "Outre-Mer", -20.8823, 55.4504, countryCode = "RE"),
            CityLocation("pop_fort_de_france", "Fort-de-France", "97200", "Martinique (972)", "Outre-Mer", 14.6161, -61.0588, countryCode = "MQ"),
            CityLocation("pop_pointe_a_pitre", "Pointe-à-Pitre", "97110", "Guadeloupe (971)", "Outre-Mer", 16.2412, -61.5361, countryCode = "GP"),
            // Grandes métropoles internationales
            CityLocation("int_londres", "Londres", "UK", "Royaume-Uni", "Europe", 51.5074, -0.1278, countryCode = "GB"),
            CityLocation("int_bruxelles", "Bruxelles", "BE", "Belgique", "Europe", 50.8503, 4.3517, countryCode = "BE"),
            CityLocation("int_geneve", "Genève", "CH", "Suisse", "Europe", 46.2044, 6.1432, countryCode = "CH"),
            CityLocation("int_lausanne", "Lausanne", "CH", "Suisse", "Europe", 46.5197, 6.6323, countryCode = "CH"),
            CityLocation("int_luxembourg", "Luxembourg", "LU", "Luxembourg", "Europe", 49.6116, 6.1319, countryCode = "LU"),
            CityLocation("int_monaco", "Monaco", "98000", "Principauté de Monaco", "Europe", 43.7384, 7.4246, countryCode = "MC"),
            CityLocation("int_madrid", "Madrid", "ES", "Espagne", "Europe", 40.4168, -3.7038, countryCode = "ES"),
            CityLocation("int_barcelone", "Barcelone", "ES", "Espagne", "Europe", 41.3851, 2.1734, countryCode = "ES"),
            CityLocation("int_rome", "Rome", "IT", "Italie", "Europe", 41.9028, 12.4964, countryCode = "IT"),
            CityLocation("int_milan", "Milan", "IT", "Italie", "Europe", 45.4642, 9.1900, countryCode = "IT"),
            CityLocation("int_berlin", "Berlin", "DE", "Allemagne", "Europe", 52.5200, 13.4050, countryCode = "DE"),
            CityLocation("int_amsterdam", "Amsterdam", "NL", "Pays-Bas", "Europe", 52.3676, 4.9041, countryCode = "NL"),
            CityLocation("int_lisbonne", "Lisbonne", "PT", "Portugal", "Europe", 38.7223, -9.1393, countryCode = "PT"),
            CityLocation("int_marrakech", "Marrakech", "MA", "Maroc", "Afrique du Nord", 31.6295, -7.9811, countryCode = "MA"),
            CityLocation("int_casablanca", "Casablanca", "MA", "Maroc", "Afrique du Nord", 33.5731, -7.5898, countryCode = "MA"),
            CityLocation("int_rabat", "Rabat", "MA", "Maroc", "Afrique du Nord", 34.0209, -6.8416, countryCode = "MA"),
            CityLocation("int_tanger", "Tanger", "MA", "Maroc", "Afrique du Nord", 35.7595, -5.8340, countryCode = "MA"),
            CityLocation("int_agadir", "Agadir", "MA", "Maroc", "Afrique du Nord", 30.4278, -9.5981, countryCode = "MA"),
            CityLocation("int_alger", "Alger", "DZ", "Algérie", "Afrique du Nord", 36.7538, 3.0588, countryCode = "DZ"),
            CityLocation("int_oran", "Oran", "DZ", "Algérie", "Afrique du Nord", 35.6971, -0.6308, countryCode = "DZ"),
            CityLocation("int_tunis", "Tunis", "TN", "Tunisie", "Afrique du Nord", 36.8065, 10.1815, countryCode = "TN"),
            CityLocation("int_dakar", "Dakar", "SN", "Sénégal", "Afrique de l'Ouest", 14.7167, -17.4677, countryCode = "SN"),
            CityLocation("int_abidjan", "Abidjan", "CI", "Côte d'Ivoire", "Afrique de l'Ouest", 5.3600, -4.0083, countryCode = "CI"),
            CityLocation("int_montreal", "Montréal", "CA", "Québec • Canada", "Amérique du Nord", 45.5017, -73.5673, countryCode = "CA"),
            CityLocation("int_new_york", "New York", "US", "États-Unis", "Amérique du Nord", 40.7128, -74.0060, countryCode = "US"),
            CityLocation("int_dubai", "Dubaï", "AE", "Émirats Arabes Unis", "Moyen-Orient", 25.2048, 55.2708, countryCode = "AE"),
            CityLocation("int_tokyo", "Tokyo", "JP", "Japon", "Asie", 35.6762, 139.6503, countryCode = "JP")
            )
        }

        val EASTER_EGG_CITIES: List<CityLocation> by lazy {
            listOf(
                CityLocation("egg_atlantide", "Atlantide 🧜‍♂️", "99000", "Cité Mythique", "Océan Perdu", 25.0000, -71.0000),
                CityLocation("egg_poudlard", "Poudlard ⚡", "99734", "Écosse Magique", "Royaume-Uni", 56.4907, -5.0772),
                CityLocation("egg_polenord", "Village du Père Noël 🎅", "96930", "Laponie Polaire", "Finlande", 66.5436, 25.8472),
                CityLocation("egg_meru3000", "Méru An 3000 🚀", "60110", "Dôme Climatique", "Hauts-de-France du Futur", 49.2372, 2.1350)
            )
        }
    }
}
