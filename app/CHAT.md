# Chats

Les chats du menu **Chat** utilisent l’entité `Chat`. Ils peuvent être globaux ou rattachés à une section, une activité ou une équipe. Les messages et les repères de lecture référencent l’identifiant du chat.

## Accès

La modale de création ou de modification d’une équipe permet d’activer son chat. Un chat est créé au premier enregistrement de l’activation et apparaît dans le menu **Chat** sous le nom de l’équipe. Le renommage et la désactivation conservent les messages. Le bouton **Réinitialiser le chat** demande confirmation avant de supprimer les messages et les repères de lecture. La migration V26 conserve l’activation des chats déjà présents.

Pour ces chats d’équipe, la lecture et l’écriture sont réservées aux adhérents actuellement affectés à l’équipe (hors liste d’attente et adhésions annulées), à leurs représentants, ainsi qu’aux encadrants et référents de cette équipe. Les droits suivent immédiatement les changements d’effectif et d’intervenants, sans permission par rôle global. Une équipe archivée disparaît de la liste et son chat n’est plus accessible ; son historique est conservé. Ces chats sont gérés depuis les équipes et ne sont pas modifiables ou supprimables dans l’administration des chats. L’activation générale du Chat reste applicable.

Pour les chats de section, d’activité et globaux :

La lecture est accordée si au moins une des conditions suivantes est satisfaite :

- Le compte est lié à l’activité du chat en tant qu’adhérent, encadrant, référent d’activité ou référent de la section de cette activité.
- Pour un chat de section, le compte est référent de cette section ou lié à une activité de cette section.
- Une permission explicite est configurée pour l’un de ses rôles.

Les adhésions en liste d’attente et annulées ne créent pas de lien. Les autres états et le surclassement conservent la lecture. Les relations d’encadrement et de référent d’activité proviennent des affectations existantes. Les référents de section sont affectés dans Administration → Sections, indépendamment des rôles globaux du compte.

Les permissions par rôle sont additives et indépendantes du rattachement pour les rôles restants, notamment `ROLE_USER` et `ROLE_ENCADRANT`. Cocher un rôle accorde la lecture à tous les comptes qui le possèdent, même hors de l’activité ou de la section. Une permission comporte en plus le droit d’écriture ; la présence d’une permission signifie le droit de lecture. Un rattachement seul ouvre la lecture, jamais l’écriture. Aucun rôle administratif ne contourne ces règles.

Un chat global utilise uniquement les permissions par rôle pour définir son audience. Pour le rendre accessible à tous les adhérents, ajouter `ROLE_USER` en lecture. Un chat rattaché peut être créé sans permission explicite ; un chat global doit avoir au moins un rôle en lecture. La visibilité et le droit d’écriture sont revérifiés à chaque requête. La révocation d’un lien retire l’accès sauf si une autre liaison ou une permission par rôle l’accorde encore.

## Administration et API

La gestion s’ouvre depuis le bouton « Administration » de la page Chat, visible uniquement par les administrateurs. Ils peuvent accéder à cette page même lorsque le Chat est désactivé pour les autres utilisateurs. La modale permet de créer, modifier et supprimer les chats. Elle utilise `GET/POST /param/chats` et `PUT/DELETE /param/chats/{id}`. La configuration comporte `nom`, `cible` (`SECTION`, `ACTIVITE`, `ASSOCIATION` pour global), `cibleId` et `permissions` (`role`, `ecriture`). Un chat global ne porte aucun identifiant de cible. Une contrainte en base interdit tout rattachement incohérent ou simultané à une section et une activité.

L’API des comptes authentifiés utilise le même identifiant positif pour tous les chats :

- `GET /chat` : chats accessibles avec `unreadCount` et `canWrite`.
- `GET /chat/{id}/messages` : 50 derniers messages dans l’ordre chronologique ; `beforeId` ou `afterId` permettent de paginer, sans les combiner.
- `POST /chat/{id}/messages` avec `{ "content": "Bonjour" }` : message de 1 à 2000 caractères (HTTP 201). L’identité provient de la session.
- `POST /chat/{id}/read` avec `{ "lastMessageId": 123 }` : accusé de lecture pour un message de ce chat. Le repère ne recule jamais.

Les messages sont affichés comme texte, sans interprétation HTML. L’actualisation a lieu toutes les cinq secondes ; une erreur d’envoi conserve le brouillon. Les compteurs ignorent les messages du compte connecté et sont partagés entre appareils.

## Migration

Le changelog `v2/chat.xml` crée les tables unifiées `chats`, `chat_permissions`, `chat_messages`, `chat_reads` et `section_referents`. Le changelog `v2/changeset-v10.xml` ajoute les contraintes de cohérence des rattachements et du contenu des messages aux bases déjà créées ; les données valides existantes sont conservées. Le changelog `v2/changeset-v12.xml` supprime les anciens rôles globaux de référent et leurs permissions de chat ; les affectations aux sections et activités restent la source des liens. Le changelog `v2/changeset-v13.xml` supprime le rôle Communication de section et ses permissions de chat.

Les permissions déjà enregistrées deviennent toutes indépendantes du rattachement, y compris `ROLE_USER` : un tel droit explicite donne donc désormais accès à tous les adhérents. Retirer cette permission pour limiter la lecture aux seules personnes liées au rattachement. La suppression d’un chat supprime ses messages, permissions et repères. La suppression d’une section ou activité supprime les chats directement rattachés ; les chats globaux restent conservés.
