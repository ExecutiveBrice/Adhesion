http://localhost:8000/swagger-ui/index.html

## Docker et migrations Liquibase

Compose active Liquibase au démarrage de `app_adhesion`, après que PostgreSQL est prêt. Le changelog `db/changelog/db.changelog-master.xml` et ses fichiers inclus sont embarqués dans le JAR depuis `app/src/main/resources/db/changelog`. Aucun volume supplémentaire n’est nécessaire.

Après une modification des migrations, reconstruire le JAR puis l'image Docker depuis la racine du dépôt :

```sh
mvn -f app/pom.xml -DskipTests package
docker compose up -d --build
```

Liquibase applique les migrations manquantes sur la base configurée pour l'application. La configuration locale conserve cette activation avec `docker compose -f docker-compose.yml -f docker-compose.local.yml up -d --build`.

## Adresse publique et CORS en production

Les conteneurs Adhesion rejoignent le réseau Docker externe `traefik_web`, auquel Traefik doit déjà être connecté. La surcharge `docker-compose.local.yml` laisse Compose créer un réseau propre au projet pour le développement local.

`DNS_NAME` contient le domaine de base, par exemple `association.fr`. Faites pointer `adhesion.association.fr` vers Traefik. Le front est servi à la racine de ce sous-domaine et l’API sous `/api`. Le résolveur TLS `myresolver` de Traefik doit pouvoir émettre un certificat pour ce sous-domaine.

L’origine autorisée par défaut est `https://adhesion.${DNS_NAME}`. Si `ADHESION_SECURITY_CORS_ALLOWED_ORIGINS` est déjà défini dans le `.env` du serveur, incluez le nouveau sous-domaine dans la liste.

```dotenv
ADHESION_SECURITY_CORS_ALLOWED_ORIGINS=https://adhesion.association.fr
```

Chaque origine contient le protocole et, si nécessaire, le port. Séparez les origines par des virgules. La surcharge `docker-compose.local.yml` conserve par défaut `http://localhost:4200` et `https://localhost:4200` pour le développement.

Pour la bascule, compilez le [front](client/README.md) et le JAR, puis relancez les deux services depuis le répertoire de déploiement.

```sh
mvn -f app/pom.xml -DskipTests package
docker compose up -d --build app_adhesion client_adhesion
```

Si le modèle d’e-mail de réactivation est déjà enregistré et contient l’ancienne adresse, actualisez ce lien dans l’administration. Une réponse `403 Invalid CORS request` à la connexion peut indiquer que l’origine du navigateur manque dans la liste configurée.

## API externe du calendrier des séances

Les trois routes renvoient des tableaux JSON.

- `GET /externe/v1/seances` renvoie les séances avec leur titre, leurs horaires locaux, leur état et leur commentaire. Les paramètres `dateDebut` et `dateFin` sont obligatoires, au format `AAAA-MM-JJ`. Les deux dates sont incluses et l’écart maximal est de 370 jours.
- `GET /externe/v1/activites` renvoie les noms d’activités triés, sans doublons ni noms vides, par exemple `["Pilates", "Yoga"]`.
- `GET /externe/v1/salles` liste les salles avec les champs `id`, `nom`, `adresse` et `couleur`.

Chaque séance contient un objet `activite` avec les champs `id`, `nom`, `horaire` et `lien`, ainsi qu’un objet `salle` au même format que la liste des salles. Utiliser `activite.nom` pour regrouper les séances qui partagent un nom et `salle.id` pour filtrer par salle. Le champ `salle` vaut `null` si aucune salle n’a été affectée à la séance.

Dans [Swagger UI](http://localhost:8000/swagger-ui/index.html), sélectionner **Calendrier externe**, ouvrir une route et cliquer sur **Try it out**. Saisir la clé de test dans `X-API-Key`, puis cliquer sur **Execute**. Pour réutiliser la même clé sur les trois routes, la saisir dans **Authorize** et laisser le champ `X-API-Key` vide. Pour tester une autre clé dans le champ, retirer d’abord la clé saisie dans **Authorize**.

La [spécification OpenAPI du calendrier](http://localhost:8000/v3/api-docs/calendrier-externe) est disponible au format JSON. En production, ces chemins sont préfixés par `/api`.

Définir `ADHESION_CALENDRIER_API_KEY` dans l’environnement de l’application ou dans le fichier `.env` du serveur avec Docker Compose, puis recréer le conteneur `app_adhesion`. Générer une clé aléatoire avec `openssl rand -hex 32` et la conserver côté serveur. Les appels HTTPS présentent la clé dans l’en-tête `X-API-Key`.

```sh
curl --header "X-API-Key: ${ADHESION_CALENDRIER_API_KEY}" \
  'https://adhesion.association.fr/api/externe/v1/seances?dateDebut=2026-09-01&dateFin=2026-09-30'
```

L’API répond `401` si la clé est absente, invalide ou si la variable est vide. Une période invalide renvoie `400` et une période sans séances renvoie `200` avec `[]`.

## Journalisation des paramètres au démarrage

Dans `application.yml`, définissez `adhesion.logging.startup-parameters: true`, puis redémarrez l’application. Le serveur journalise au niveau `INFO` les profils Spring et les valeurs résolues des principaux réglages serveur, base de données, boutique, calendrier et Brevo. Les valeurs du fichier `.env` sont prises en compte lorsque Compose les transmet au conteneur et que Spring les utilise pour configurer l’application. Les URL affichent leur adresse de connexion, sans les paramètres de requête.

Pour chaque valeur masquée en tout ou partie, y compris les URL, le journal indique la longueur de la valeur complète et, à partir de cinq caractères, son premier et son dernier caractère.

Sous Docker, consultez le journal avec `docker compose logs app_adhesion`.

## Contacts newsletter Brevo

`NewsletterContactService` est un service serveur distinct d’`EmailService`, qui continue à envoyer les emails transactionnels avec le SDK Brevo existant. Son client API est indépendant du client global transactionnel. Il ne crée aucun compte, rôle ou adhérent, notamment pour les personnes extérieures. Aucun état d’abonnement n’est enregistré localement : Brevo reste la référence.

Configurer uniquement sur le serveur (variables transmises au conteneur par `docker-compose.yml`) :

| Variable | Usage |
| --- | --- |
| `BREVO_APIKEY_PRIVATE` | Clé API existante, jamais transmise au navigateur |
| `BREVO_NEWSLETTER_LIST_ID` | Identifiant numérique de la liste **Newsletter ALOD**, à relever dans Brevo |

L’application démarre sans configuration newsletter ; seules ses opérations échouent avec une erreur de configuration. La liste doit déjà exister : le service ne la crée pas à partir de son nom. Les personnes qui demandent l’inscription ont déjà validé leur adresse email dans le parcours appelant : aucun email de confirmation supplémentaire n’est envoyé par ce service.

Les opérations Java disponibles sont :

- `getStatus(email)` lit Brevo et distingue contact absent, non inscrit à cette liste, abonné, désabonné de cette liste et bloqué globalement. Le blocage et `listUnsubscribed` priment sur l’appartenance à la liste.
- `createContact(email)` crée uniquement un contact absent, sans liste et sans modifier les flags de blocage. Un contact existant est conservé tel quel. En cas de création concurrente, son statut est relu, sans utiliser `updateEnabled=true`.
- `addToNewsletter(email)` suit une **demande explicite de la personne avec une adresse déjà validée** : il crée le contact si nécessaire et l’ajoute directement à la liste, sans double opt-in. La mise à jour contient uniquement `listIds` : les autres listes et flags restent conservés. Le statut est relu dans Brevo avant de renvoyer `SUBSCRIBED`. Un abonné existant renvoie `ALREADY_SUBSCRIBED`. Un contact bloqué ou désabonné de cette liste renvoie `RESUBSCRIPTION_REQUIRED` sans mutation : sa réinscription reste un parcours distinct, explicitement confirmé, qui doit être traité dans Brevo. La validation préalable de l’email ne constitue pas une autorisation de lever un désabonnement.
- `synchronize(emails)` déduplique les adresses après suppression des espaces extérieurs et passage en minuscules, puis crée les contacts manquants sans les abonner. Fournir les adresses de destination déjà résolues (adresse du représentant lorsque applicable) : un parent représentant plusieurs enfants n’entraîne qu’une opération. Tous les états d’abonnement existants restent conservés, y compris une personne retirée de la liste sans flag de désabonnement. La synchronisation n’inscrit ni ne réinscrit automatiquement les personnes.

Les parcours `createContact`, `synchronize` et `addToNewsletter` conservent les désabonnements existants. `getStatus` permet de consulter les changements d’abonnement effectués dans Brevo.

La page Administration propose dans « Contacts Brevo » le bouton « Remplir la liste et réabonner les contacts », réservé au rôle ADMIN. Après confirmation, `POST /newsletter/contacts/sync` lance un traitement en arrière-plan ; `GET /newsletter/contacts/sync` permet d’en suivre le bilan, également après retour sur la page. Toutes les adresses des adhérents sont prises en compte, sans filtre d’année, avec l’adresse du représentant quand `emailRepresentant` est activé. Les adresses sont normalisées et dédupliquées ; les adresses absentes ou invalides sont ignorées. Aucun e-mail n’est envoyé par cette opération.

Ce parcours administratif appelle `subscribeFromAdministration` : il crée les contacts absents, ajoute la liste configurée et remet `emailBlacklisted` à `false`. **Ce déblocage e-mail est global dans Brevo**, même si seule la liste Newsletter ALOD est ajoutée. Les autres listes et les paramètres SMS/transactionnels ne sont pas modifiés. Le statut est relu après chaque mise à jour : un désabonnement propre à la liste qui reste présent est signalé dans le bilan et doit être vérifié dans Brevo. Le lancement est consigné dans le journal d’audit.

Un seul lot tourne par instance serveur. En cas d’erreur Brevo, le lot s’arrête et conserve le bilan partiel ; une relance explicite reprend en vérifiant chaque statut. Le suivi est conservé en mémoire jusqu’au prochain lot ou au redémarrage de l’application ; un redémarrage interrompt le traitement. En déploiement multi-instance, le suivi nécessite de rester sur la même instance.

La modale d’un adhérent enregistré utilisant sa propre adresse affiche l’abonnement à Newsletter ALOD, lu directement dans Brevo avec `GET /adherent/{id}/newsletter`. Le cadre newsletter est masqué lorsque la fiche utilise l’adresse du représentant (`emailRepresentant = true` avec un représentant associé). L’abonnement de cette adresse doit être géré depuis la fiche du représentant ; la modification depuis la fiche représentée est refusée côté serveur, y compris pour le secrétariat et les administrateurs. Un adhérent qui possède un représentant mais utilise sa propre adresse conserve le cadre et la gestion de son abonnement. L’adresse est résolue côté serveur depuis la fiche enregistrée. Le titulaire du compte associé à cette adresse, le secrétariat ou un administrateur peut modifier l’abonnement avec `PUT /adherent/{id}/newsletter` (`subscribed`, `expectedEmail`). L’inscription par le titulaire exige une adresse validée ; la désinscription reste possible sans cette validation. Le secrétariat et les administrateurs disposent également du droit d’inscrire une adresse non validée, comme dans le parcours administratif de remplissage. Le serveur contrôle la propriété de l’adresse ou le rôle de gestion et refuse une modification si elle a changé depuis la consultation. Les autres membres du foyer et les autres rôles autorisés à consulter les fiches peuvent lire le statut ; le bouton reste visible mais désactivé quand ils ne peuvent pas modifier l’abonnement de cette adresse.

L’inscription et le réabonnement explicites utilisent `subscribeByOwner`, qui vérifie le résultat Brevo et peut lever le blocage global e-mail après confirmation dans la modale. La désinscription utilise `unlinkListIds` pour retirer uniquement la liste configurée, sans supprimer le contact ni bloquer ses autres communications. Les fiches partageant une adresse partagent cet abonnement. Une réponse incertaine impose une actualisation du statut avant une autre modification ; un désabonnement propre à la liste qui persiste est signalé. Le bouton administratif de remplissage décrit ci-dessus peut réinscrire une adresse retirée par son titulaire lors d’une nouvelle synchronisation explicite.

Les appels contacts sont sérialisés et espacés sous la limite générale de 10 requêtes/s par instance. Les délais de connexion/lecture/écriture sont bornés. `NewsletterApiException` expose le code HTTP, le caractère réessayable et `retryAfter`, sans conserver la réponse Brevo ni ses données personnelles. Une réponse 429 ou un quota restant nul suspend les appels jusqu’au délai indiqué par `Retry-After`/`x-sib-ratelimit-reset` (60 s par défaut). Le lot s’arrête à la première erreur ; il peut être relancé après ce délai, les créations étant idempotentes par consultation préalable. Aucune requête POST n’est rejouée automatiquement en cas de panne ou de réponse incertaine. En cas de plusieurs instances ou de consommateurs partageant la clé, les quotas sont communs : les réponses Brevo restent déterminantes.

Documentation officielle vérifiée le 14 octobre 2026 : [détails d’un contact](https://developers.brevo.com/reference/get-contact-info), [création](https://developers.brevo.com/reference/create-contact), [ajout à une liste par mise à jour du contact](https://developers.brevo.com/reference/update-contact), [limites](https://developers.brevo.com/docs/api-limits) et [en-têtes de quotas](https://developers.brevo.com/docs/limit-headers).

Tests ciblés avec réponses HTTP simulées sous le SDK réel, sans requête réseau à Brevo :

```sh
cd app
mvn -o -q -Dtest=NewsletterContactServiceTest,ParamBooleanServicesTest,AdherentEmailAuthorizationMvcTest,PasswordResetMockMvcTest test
```

## Matériel et emprunts

La page **Matériel** est accessible aux membres du CA (`ROLE_MEMBRECA`), aux administrateurs (`ROLE_ADMIN`) et à la Logistique (`ROLE_LOGISTIQUE`). Elle liste chaque objet, son zonage coloré dans le stock et sa disponibilité. Les filtres permettent de rechercher un objet, un zonage ou un emprunteur.

Les adhérents ayant le rôle **Logistique** configurent les emplacements depuis le bouton **Gérer les zonages** de la page **Matériel**. La modale permet d’ajouter, de modifier et de supprimer les zonages, avec un nom et une couleur. À sa fermeture, la liste du matériel et les zonages sont actualisés. Les objets s’ajoutent depuis le bouton **Ajouter du matériel**, en choisissant leur zonage.

Pour un membre du CA, le bouton **Emprunter** enregistre l’utilisateur connecté. Pour un administrateur, il ouvre une modale de sélection parmi les membres du conseil d’administration, avec son propre nom présélectionné s’il appartient au CA. La carte indique les quantités empruntées ; les noms des emprunteurs et les dates se consultent dans le journal et le calendrier. L’emprunteur ou n’importe quel administrateur peut le **Restituer**. Deux utilisateurs ne peuvent pas emprunter simultanément le même objet. Un zonage contenant du matériel ne peut pas être supprimé.

Les cartes réservent un emplacement à la photo du matériel. Les adhérents ayant le rôle **Logistique** peuvent l’ajouter à la création ou avec **Ajouter une photo** / **Modifier**, puis la remplacer ou la retirer. Les photos JPEG et PNG (5 Mo et 40 mégapixels maximum) se recadrent manuellement dans un cadre 4:3, identique à la zone photo des cartes. Le déplacement à la souris ou au doigt, les curseurs de position et le zoom permettent de choisir la zone conservée. Le recadrage doit être validé ou annulé avant l’enregistrement ; une annulation conserve la photo précédente. La photo validée est exportée en JPEG 640 × 480 pixels puis normalisée côté serveur. Sur les écrans de moins de 768 px, une seule carte est affichée par ligne. La photo est stockée avec le matériel dans la colonne `materiel.image` (texte contenant une data URL). Hibernate ajoute cette colonne au démarrage ; `app/sql/migration-materiel-image.sql` permet aussi de l’ajouter manuellement. Une modification sans photo conserve l’image existante.

Chaque matériel possède un **Journal d’emprunt**, accessible au CA, aux administrateurs et à la Logistique, avec les emprunteurs, les dates d’emprunt et de retour, et les personnes ayant enregistré ces opérations. Les noms restent conservés même après la suppression d’un compte. Les emprunts encore en cours avant l’ajout du journal sont repris ; les anciens emprunts déjà terminés ne peuvent pas être reconstitués.

L’état **Hors service (HS)** peut être renseigné à l’ajout. Dans la liste, les membres du CA et les administrateurs peuvent modifier la quantité hors service avec le bouton **HS**, gris lorsque le matériel est en service et rouge lorsqu’au moins une unité est hors service. Le matériel reste **Disponible** ou **Emprunté**, indépendamment de HS, et peut toujours être emprunté ou restitué. Une restitution conserve le statut HS. Le zonage et le groupe état/bouton HS restent chacun sur une seule ligne.

Chaque changement effectué avec le bouton **HS** ajoute au journal une entrée **Déclaré hors service** ou **Remis en service**, avec la date et le nom de la personne qui a enregistré le changement. Un changement HS conserve l’emprunt en cours. Une requête répétant le même état ne crée pas de doublon.

Les tables `zonage`, `materiel` et `emprunt_materiel` sont créées au démarrage par la configuration Hibernate existante (`ddl-auto: update`). Les matériels existants sont en service par défaut. Les endpoints `/materiel` appliquent les mêmes restrictions de rôles côté serveur. Sur une base possédant déjà le journal, exécuter `app/sql/migration-journal-hs.sql` avant le déploiement pour autoriser les entrées HS sans emprunteur.

Le rôle **Logistique** se gère depuis l’administration ou la fiche adhérent. Seuls les adhérents ayant le rôle **Logistique** disposent du bouton **Modifier** sur chaque matériel. Ils peuvent changer le nom, la quantité, le zonage ou la photo et supprimer la fiche après confirmation. La suppression est refusée tant que le matériel est emprunté et supprime également son journal d’emprunt.

Avant de déployer ce rôle sur une base existante, exécuter `app/sql/migration-logistique.sql` pour mettre à jour la contrainte des rôles (après `migration-roles.sql` si la base utilise encore les anciennes tables).
