# KOOMA-I 5.2 — Formats entrants de carte TCP/MQTT

Nouvelle inspection statique de l'archive utilisateur Venii_1.2.9_APKPure (1).xapk, com.veniibot.apk, classes.dex SHA-256 708b6ca54c235a66e63c7a12d393b86dbbd7e7ec94c3af21a16795d57ef2552a. Pas d'exécution de l'APK, pas de connexion au robot ni aux serveurs.

## Preuve de réception

Offsets en unités de code DEX dans chaque méthode (pas en octets) :

| Transport | Méthode | Comparaison d'identifiant | Branche de traitement |
|---|---|---|---|
| TCP | Lc/y/c/j/d;->a (568 unités) | 1219 : 254–257 | 458 : log nouvelle carte, 467–486 : getContent, toString, MapEntity, JSON.parseObject |
| TCP | même méthode | 1220 : 258–261 | 414 : log carte, 423–434 : getContent, toString, Base64.decode |
| MQTT | Lc/y/c/j/e;->a (705 unités) | 1219 : 218–221 | 465 : nouvelle carte, 478–492 : getContent, toString, JSON.parseObject(MapEntity) |
| MQTT | même méthode | 1220 : 222–225 | 406 : carte, 432–443 : getContent, toString, Base64.decode |

Le gestionnaire TCP commence par OriginalData.getBodyBytes puis JSON.parseArray et itère sur NativeCommandMessage. Le gestionnaire MQTT commence par MqttMessage.getPayload et JSON.parseArray. Cela établit que le logiciel officiel prévoit la **réception** de ces deux types de carte via les deux canaux. Cela ne garantit ni leur émission sur le firmware du N1 Max, ni l'absence de préconditions. Aucun ordre de requête 1219/1220 n'est établi.

- 1219 : MapEntity JSON. Le chemin de rendu distinct documenté dans format-carte-venii129.md lit map, width, height et décompresse Base64/LZ4.
- 1220 : octets Base64. Le format interne binaire n'a pas encore été déterminé ; ne pas supposer une grille de dimensions arbitraires.
- Le code 1707 apparaît également dans des appels d'envoi dans DeviceSweepVeniiActivity$h et CustomSettingsVeniiActivity$a : ne pas l'envoyer sans déterminer ses effets.
- Une méthode de rendu Lc/y/c/k/k;->b sépare les octets signés -1, 0 et 127 en trois listes de points. Cette observation ne suffit pas à établir leurs couleurs ou significations physiques sur le N1 Max ; aucun changement de palette en conséquence.

## Changement KOOMA-I

L'écoute passive reste identique. Le rapport affiche désormais le nombre de contenus 1219 avec structure MapEntity reconnue, et de contenus 1220 décodables en octets Base64 dans les limites existantes. Aucun contenu brut ni coordonnée n'est inclus dans le rapport. Une structure MapEntity reconnue n'est pas encore une grille valide : le décodeur existant doit réussir avant affichage. Une carte structurée 1219 est préférée aux messages incomplets ultérieurs, et un contenu 1220 Base64 non vide est préféré à un texte incompatible. La dernière occurrence à rang égal est conservée. Limite de 500 000 caractères par candidat inchangée. Les autres fonctions et commandes réelles 5.1.1 sont inchangées.

Validation matérielle encore nécessaire. Aucun nouveau code envoyé au robot ; pas de mode démonstration.
