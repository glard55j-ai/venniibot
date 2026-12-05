# KOOMA-I 5.8 — Historique des observations réelles

L'accueil enregistre les états 888 interprétables reçus lors des lectures manuelles ou automatiques de l'onglet Robot, et après une commande si un état est effectivement reçu. Aucun événement de réussite n'est déduit de l'envoi d'une commande seul. Aucune session fictive n'est générée.

Une session commence lorsqu'un état 2 (nettoyage selon l'interprétation actuelle) est observé. L'état 3 (pause) prolonge une session déjà observée. La sortie vers 4, 11 ou 12 clôt la session sans affirmer que le nettoyage a été terminé avec succès. Un état inconnu, un intervalle supérieur à 60 s, un changement d'horloge, une déconnexion ou la sortie de l'écran Robot interrompt la continuité. Après une relance, les anciennes observations ouvertes sont marquées interrompues. Les sessions sont des segments observés, pas les historiques complets du firmware.

La durée estimée est la somme des intervalles entre deux échantillons consécutifs d'état 2, espacés d'au plus 60 s. Même ces intervalles ne prouvent pas une activité continue ; aucune mesure précise de durée totale n'est prétendue. Les pauses et périodes sans lecture ne sont pas ajoutées. La batterie (code 60, interprétation estimée) indique seulement une variation en points de pourcentage entre lectures disponibles, pas des Wh ou une consommation énergétique mesurée.

Historique privé dans SharedPreferences, limité à 60 segments et 120 événements de changement d'état/interruption. Effacement local volontaire après confirmation. Aucun compte, envoi réseau supplémentaire, enregistrement cartographique automatique ou modification des commandes. Les données d'observations sont limitées à l'accueil, pas aux lectures du centre technique ou de l'explorateur LiDAR. Le robot réel reste nécessaire pour valider les états et la batterie.

Tests automatiques : sessions, pauses, interruptions, absence d'extrapolation, sauvegarde/restauration et limites de rétention.
