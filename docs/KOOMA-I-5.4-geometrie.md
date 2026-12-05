# KOOMA-I 5.4 — Préservation des grilles et de leur géométrie

- Le diagnostic 1219 distingue maintenant les objets structurés des grilles effectivement décompressables Base64/LZ4. Une grille décompressable est prioritaire sur un objet incompatible reçu ultérieurement.
- Le rapport 1220 indique la taille du dernier bloc décodé en octets, sans divulguer son contenu. Le format binaire interne reste indéterminé.
- Les métadonnées numériques facultatives resolution, x_min et y_min sont conservées dans les sauvegardes KMP2, avec contrôle SHA-256. Les anciennes sauvegardes KMP1 restent lisibles (métadonnées absentes). Un seul emplacement privé, sans sauvegarde automatique, sans cloud.
- Les valeurs géométriques sont brutes : unités, orientation et transformation entre coordonnées robot et grille non validées. Aucun marqueur de robot ni trajectoire n'est inventé.
- Aucune commande robot nouvelle. Le déclencheur d'émission de la carte n'est pas établi.
- Tests automatiques : relecture KMP1, aller-retour KMP2, détection de corruption des cellules et des métadonnées, troncature et limites.
- La validation physique reste nécessaire avec le N1 Max. Les tests automatiques ne démontrent pas la récupération d'une carte réelle.

Version Android : 5.4-map-geometry, code 32. Branche expérimentale kooma-cartographie-v4.
