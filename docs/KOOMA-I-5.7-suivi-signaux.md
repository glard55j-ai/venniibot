# KOOMA-I 5.7 — Observation de position et trajectoire

La page Cartographie affiche les statistiques des messages candidats 1600 (position) et 1599 (trajectoire) pendant une écoute passive de 15 ou 45 s, puis le résultat final. Le compteur de grilles 1219 effectivement décodables est également visible. Les mises à jour intermédiaires sont déclenchées par les trames reçues, au maximum une par seconde ; elles ne sont pas un flux de positions continu.

Pour chaque code : nombre de messages, nombre de changements textuels entre contenus consécutifs comparables, présence d'un objet JSON de premier niveau comportant deux champs numériques finis x/y et intervalle entre première et dernière observation. Ce sont des indices structurels, pas une validation des coordonnées. Un changement textuel peut provenir d'un autre champ ou de la sérialisation et ne démontre pas un déplacement. Les échantillons de comparaison sont limités à 65 536 caractères par code et supprimés à la fin de l'écoute. Aucun contenu brut, aucune coordonnée ou empreinte de position n'est inclus dans le rapport partagé. Les rapports de carte candidats existants sont traités comme auparavant.

Le réseau Wi-Fi 192.168.78.x est préféré pour l'écoute ; les sockets sont liés au réseau sélectionné sans modifier la liaison réseau du processus. Aucun ordre de mouvement nouveau, aucune simulation, aucune position inventée. Les sauvegardes de la 5.4 et les commandes de la 5.6 sont conservées.

La carte, la position physique, la trajectoire et la conversion des coordonnées ne sont pas encore validées sur le robot. Les tests automatiques existants et la compilation Android ne remplacent pas l'essai matériel.
