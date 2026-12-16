# SaveFunds — Migration V2

Date : 16 novembre 2026.

Ce document présente le cadrage initial de la V2. La branche `develop` intègre le dossier mensuel, la synthèse TVA par période et le score de santé financière calculé à partir des comptes annuels BNB.

## Positionnement

Faire évoluer SaveFunds, actuellement orienté vigilance financière, vers une application de précomptabilité et de collaboration entre entrepreneurs et comptables.

Promesse proposée : **« Vos documents sont prêts pour le comptable. Vous savez ce qu’il vous reste à faire. »**

Public initial : indépendants, petites entreprises et cabinets comptables qui les accompagnent. Le premier objectif est de réduire les justificatifs manquants, les doubles saisies et les échanges dispersés autour du dossier mensuel.

SaveFunds prépare et organise le travail avec le comptable. La V2 initiale ne vise pas à remplacer son logiciel de comptabilité ni son jugement professionnel.

## Premier périmètre proposé

### Côté entrepreneur

- Photographier un justificatif ou importer une facture et conserver son original.
- Saisir une dépense manuellement ; lorsque la reconnaissance automatique est disponible, vérifier et confirmer les informations proposées.
- Suivre chaque pièce : **reçu → à compléter, si nécessaire → transmis → validé par le comptable**. La validation concerne le traitement du dossier ; elle ne garantit pas à elle seule la déductibilité fiscale.
- Identifier les dépenses sans justificatif et répondre aux demandes de précision sur la pièce concernée.
- Consulter les échéances connues et une liste courte d’actions à effectuer.

### Côté comptable

- Accéder aux dossiers des entreprises auxquelles il est autorisé à collaborer.
- Consulter les originaux et les données saisies, demander une précision et suivre la réponse au même endroit.
- Repérer les dossiers incomplets et suivre le traitement de plusieurs clients.
- Disposer d’un historique des modifications, des échanges et des changements de statut.
- Exporter les données et les justificatifs avec un lien explicite entre chaque dépense et sa pièce.

Les accès, les originaux et les historiques doivent rester isolés par entreprise, avec des droits distincts pour l’entrepreneur et le comptable.

## Différenciation à tester

Proposer un **« point de gestion en cinq minutes »** : une synthèse courte, compréhensible et orientée vers des actions concrètes.

Exemple fictif :

> Deux justificatifs manquent. Une dépense ressemble à un doublon. Votre comptable attend une réponse sur une facture. Trois paiements arrivent à échéance.

Chaque alerte doit renvoyer aux données qui l’expliquent. Un doublon potentiel reste une suggestion à vérifier, sans suppression automatique. Les échéances reposent sur les informations effectivement disponibles.

Trois engagements proposés :

1. Une prise en main simple, sans vocabulaire comptable inutile.
2. Un dossier exportable avec ses documents et son historique de traitement.
3. Une collaboration ouverte à différents cabinets, avec des connexions automatiques ajoutées progressivement.

Ces pistes sont des hypothèses de valeur à valider auprès d’entrepreneurs et de comptables, pas des fonctionnalités exclusives démontrées sur le marché. Un export générique ne garantit pas une intégration automatique avec tous les logiciels comptables.

## Lien avec l’existant et étapes de migration

1. **Étudier l’existant** : inventorier les modèles de données, les imports CSV, le `FinancialSnapshot` et le moteur de vigilance ; identifier ce qui peut être réutilisé sans assimiler une donnée financière agrégée à une pièce comptable.
2. **Construire le parcours principal** : dépense, justificatif, demande de précision, partage, statut, historique et export. Définir les règles d’accès et les critères de validation avec un cabinet pilote.
3. **Ajouter la synthèse d’actions** : pièces manquantes, réponses attendues, échéances et doublons potentiels, avec des résultats vérifiables.
4. **Étendre après validation** : reconnaissance documentaire plus avancée, connecteurs comptables et bancaires, facturation et prévisions de trésorerie. Les déclarations fiscales et une comptabilité complète restent hors du premier périmètre.

La documentation d’ingestion décrit le socle existant et reste applicable à celui-ci. La présente orientation n’autorise pas la suppression de données ni le remplacement immédiat des fonctionnalités V1. Le schéma cible, la reprise des données et la stratégie de retour arrière seront définis avant toute migration technique.

## Validation de l’utilité

Mesurer, avant puis pendant un pilote :

- le temps passé par l’entrepreneur à préparer son dossier mensuel ;
- le nombre de justificatifs manquants et de demandes de précision ;
- le temps consacré par le cabinet à compléter un dossier ;
- la capacité à retrouver l’original, les échanges et la raison d’un statut.

Aucun gain chiffré n’est promis à ce stade. La priorité est de vérifier qu’un entrepreneur comprend ce qu’il doit faire et qu’un comptable peut exploiter le dossier sans ressaisie inutile.

## Repères concurrentiels et décisions ouvertes

[Falco](https://www.falco-app.be/), édité par [Horus](https://www.horussoftware.be/faq/), propose déjà la collecte de justificatifs, la facturation, la trésorerie et les échanges avec le comptable. La simple numérisation de factures n’est donc pas une différenciation suffisante. La référence évoquée à « Acompta.be » reste à identifier ; elle ne doit pas être assimilée à Accountable sans confirmation.

À préciser avant développement : segment pilote, formats documentaires et d’export, premier logiciel comptable à intégrer, règles de conservation, modèle tarifaire et critères d’acceptation. La facturation électronique et ses contraintes devront être étudiées si elle entre dans le périmètre.
