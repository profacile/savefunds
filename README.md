
--# SaveFunds

SaveFunds est une application de vigilance financiere pour PME/SRL belges.

## Migration V2 — précomptabilité et collaboration

L’orientation V2 retenue le 16 novembre 2026 vise à aider les entrepreneurs à rassembler leurs dépenses et justificatifs, préparer leur dossier avec leur comptable et identifier les actions à effectuer. Le premier périmètre proposé couvre les pièces, les échanges, les statuts de traitement et l’export ; il ne remplace pas une comptabilité complète.

La branche `develop` intègre le dossier mensuel de justificatifs, la synthèse TVA par mois ou trimestre et le score SaveFunds calculé à partir des comptes annuels BNB. Le [document de migration](docs/MIGRATION_V2.md) présente le cadrage initial et les pistes d’évolution.

Le projet est organise en monorepo :

- `savefunds-backend` : API Spring Boot, moteur de vigilance, ingestion de donnees financieres.
- `savefunds-angular` : nouveau frontend Angular oriente demonstration metier.

## Nouvelle orientation metier

SaveFunds ne se limite plus a demander quatre chiffres a l'utilisateur. Le backend est concu pour ingerer des donnees financieres structurees, les normaliser dans un `FinancialSnapshot`, puis les interpreter via un moteur de vigilance.

Sources prises en charge dans le MVP backend :

- encodage manuel ;
- extrait bancaire CSV normalise ;
- export comptable CSV normalise base sur des comptes belges ;
- providers mockes BNB, PSD2/Open Banking et parsing de bilan.

## Commandes backend

```powershell
cd savefunds-backend
docker compose up -d postgres
$env:SPRING_PROFILES_ACTIVE="dev"
.\mvnw.cmd spring-boot:run
```

Tests :

```powershell
cd savefunds-backend
.\mvnw.cmd test
```

## Commandes frontend Angular

```powershell
cd savefunds-angular
npm install
npm start
```

Build :

```powershell
cd savefunds-angular
npm run build
```

L'application Angular attend le backend sur `http://localhost:8080`.
