# KOOMA-I 5.1 — Écoute LiDAR directement dans Cartographie

Branche expérimentale : `kooma-cartographie-v4`. Version : `5.1-live-lidar`, code Android 28.

## Principe

Ce développement ajoute une **écoute passive réelle** depuis la page Cartographie, sans passer par le panneau technique. Deux boutons demandent une écoute de **15 secondes** ou **45 secondes**. Ils utilisent la fonction existante `VeniiClient.listenForLidar(seconds)` :

- Découverte locale UDP du robot sur son Wi-Fi VENII ;
- Authentification existante (67) et demande d'état existante (888), puis écoute de trames ;
- **Aucun ordre de mouvement ou de nettoyage**, aucune connexion à un serveur distant, aucun envoi de données à une plateforme ;
- Résumé local des codes candidats (1219, 1220, 800062 à 800065) et signaux auxiliaires (1599, 1600, 1707), avec **types, nombres et tailles** uniquement ;
- Si le protocole produit des contenus de carte candidats (1219, 1220, 800064), passage direct à l'analyse locale par `MapExportBlocks`, `MapDocumentParser` et `MapGridDecoder` ;
- Les rares contenus réellement décodables sont affichés comme **octets bruts**, sans hypothèse sur les murs, les pièces, la position du robot ou son orientation ;
- Bouton « Copier le rapport sans données privées » : aucun jeton d'authentification, SSID, adresse MAC, coordonnée ou payload brut n'est copié.
- Le réseau utilisé est celui du robot sélectionné sur le téléphone ; l'ancienne liaison réseau du processus est restaurée après l'écoute.

Le précédent aperçu est effacé au début de chaque écoute afin de ne **jamais présenter une ancienne grille comme une carte en direct**. Si aucun bloc décodable n'arrive, l'écran affiche « AUCUNE GRILLE REÇUE » ou « AUCUNE GRILLE DÉCODABLE ».

## Test utilisateur proposé

1. Connecter le téléphone au Wi-Fi du Veniibot N1 Max.
2. Sur KOOMA-I, démarrer **volontairement** le nettoyage réel à l'aide des commandes de l'onglet Robot, après contrôle de sécurité.
3. Pendant qu'il se déplace, ouvrir **Carte → Ouvrir la cartographie**.
4. Toucher « Écouter pendant 45 s (recommandé) » et rester sur l'écran.
5. Vérifier la synthèse : nombres de trames, codes 1219/1220/800064, 1600/1707, etc.
6. Si aucune grille ne s'affiche, toucher « Copier le rapport sans données privées » et le partager pour analyse. Ne jamais poster l'export TXT brut d'une carte privée publiquement.

## Limites

L'APK ne garantit pas encore l'obtention de la véritable carte. Les essais précédents n'avaient pas montré de contenu de carte complet sur ce canal passif. Il est possible que le N1 Max transmette le plan via un autre protocole ou via son application/serveur officiel.

Une compilation GitHub Actions réussie confirme seulement le build et les tests automatiques du décodeur ; seul l'essai en présence du robot valide la réception de nouvelles trames et l'affichage réel. La cartographie et les zones de nettoyage **ne sont pas commandables** à ce stade.
