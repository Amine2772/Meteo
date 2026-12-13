## Description

<!-- Décrivez de manière claire et concise les modifications apportées par cette Pull Request et le problème résolu. -->

## Type de changement

- [ ] Correction de bug (`fix`)
- [ ] Nouvelle fonctionnalité ou amélioration (`feat`)
- [ ] Optimisation performances / batterie / 120 Hz (`perf`)
- [ ] Refactorisation / nettoyage sans changement fonctionnel (`refactor`)
- [ ] Documentation / configuration (`docs`, `chore`)

## Vérifications

- [ ] Compilation réussie avec `./gradlew assembleDebug`
- [ ] Suite de tests passée avec `./gradlew testDebugUnitTest`
- [ ] Rendu vérifié en **thème Clair** et **thème Sombre** (contrastes et absence de troncature sur écran 360 dp)
- [ ] Aucun secret / clé API ajouté, aucune allocation parasite dans les boucles de dessin 120 Hz, et respect strict de la vie privée (aucune persistance GPS ni SDK tiers)
- [ ] Si un nouveau domaine réseau est ajouté, `PRIVACY_POLICY.md` et `privacy-policy.html` ont été mis à jour

## Captures d'écran (si modification d'interface)

<!-- Ajoutez ici des captures avant/après en mode Clair et/ou Sombre le cas échéant. -->
