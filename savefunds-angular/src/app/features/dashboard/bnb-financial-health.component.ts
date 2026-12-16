import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { BnbFinancialHealth, SaveFundsApiService } from '../../core/savefunds-api.service';

@Component({
  selector: 'sf-bnb-financial-health',
  imports: [CurrencyPipe, DatePipe, DecimalPipe],
  template: `
    <section>
      <header>
        <div><h2>Santé financière</h2><p>Les chiffres décrivent la situation à la clôture du dépôt BNB.</p></div>
        <button type="button" [disabled]="loading()" (click)="calculate()">
          {{ loading() ? 'Lecture du dépôt…' : 'Lire le dernier dépôt BNB' }}
        </button>
      </header>
      @if (error()) { <p role="alert">{{ error() }}</p> }
      @if (report(); as health) {
        <p>
          @if (health.periodStart && health.periodEnd) {
            Exercice du {{ health.periodStart | date:'dd/MM/yyyy' }} au {{ health.periodEnd | date:'dd/MM/yyyy' }}
          } @else {
            Clôture {{ (health.periodEnd | date:'dd/MM/yyyy') || 'non renseignée' }}
          }
          · {{ health.model }} ·
          <a [href]="health.pdfUrl" target="_blank" rel="noopener noreferrer">Dépôt {{ health.reference }}</a>
        </p>
        <div class="score">
          <strong>{{ health.score === null ? 'Score indisponible' : health.score + ' / 100' }}</strong>
          <p>Indice de lecture des comptes · {{ health.methodVersion }}</p>
          @if (health.score === null) {
            <p>Le total s’affiche lorsque les quatre sous-notes peuvent être calculées.</p>
          } @else {
            <meter min="0" max="100" [value]="health.score" aria-label="Score de santé financière"></meter>
          }
        </div>
        <div class="indicators">
          @for (indicator of health.indicators; track indicator.key) {
            <article>
              <h3>{{ labels[indicator.key][0] }}</h3>
              <strong>{{ indicator.points === null ? 'Non calculable' : indicator.points + ' / 25' }}</strong>
              <p>{{ labels[indicator.key][1] }}</p>
              @if (indicator.percent !== null) {
                <p>Ratio {{ indicator.percent | number:'1.0-2' }} %</p>
              } @else {
                <p>{{ indicator.unavailableReason }}</p>
              }
              <small>
                {{ indicator.numeratorCode }} · {{ (indicator.numerator | currency:'EUR') ?? 'donnée manquante' }}
                / {{ indicator.denominatorCode }} · {{ (indicator.denominator | currency:'EUR') ?? 'donnée manquante' }}
              </small>
              <details>
                <summary>Barème et calcul</summary>
                <ul>
                  @for (step of indicator.scale; track step.percent) {
                    <li>{{ step.percent }} % donne {{ step.points }} / 25</li>
                  }
                </ul>
                <p>Entre deux repères, la note progresse proportionnellement et s’arrondit au point le plus proche.
                  Au-delà des extrêmes, elle reste au minimum ou au maximum.</p>
              </details>
            </article>
          }
        </div>
      }
    </section>
  `,
  styles: `
    :host { display: block; grid-column: 1 / -1; }
    section { padding: clamp(16px, 3vw, 30px); background: white; border: 1px solid #dfe6ee; border-radius: 16px; }
    header { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px; }
    button { font: inherit; color: white; background: #174875; border: 0; border-radius: 7px; padding: 8px 12px; cursor: pointer; }
    .indicators { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 220px), 1fr)); gap: 12px; }
    article { padding: 14px; background: #f3f6fa; border-radius: 12px; }
    article strong { font-size: 1.4rem; }
    .score { margin-block: 16px; }
    .score strong { font-size: 2rem; }
    meter { width: min(100%, 22rem); height: 16px; }
    details { margin-top: 12px; }
    summary { cursor: pointer; }
  `
})
export class BnbFinancialHealthComponent {
  readonly companyId = input.required<number>();
  readonly loading = signal(false);
  readonly error = signal('');
  readonly report = signal<BnbFinancialHealth | null>(null);
  readonly labels: Record<string, [string, string]> = {
    CASH: ['Trésorerie', 'Valeurs disponibles rapportées aux dettes à un an au plus.'],
    LIQUIDITY: ['Couverture des dettes', 'Actifs circulants rapportés aux dettes à un an au plus.'],
    SOLVENCY: ['Solvabilité', 'Capitaux propres rapportés au total du bilan.'],
    PROFITABILITY: ['Rentabilité', 'Résultat net de l’exercice rapporté au total de l’actif, sans annualisation.']
  };
  private readonly api = inject(SaveFundsApiService);
  private readonly destroyRef = inject(DestroyRef);

  calculate(): void {
    this.loading.set(true);
    this.error.set('');
    this.api.calculateBnbFinancialHealth(this.companyId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: report => {
        this.report.set(report);
        this.loading.set(false);
      },
      error: response => {
        this.error.set(response.error?.message || 'Le dépôt BNB est indisponible.');
        this.loading.set(false);
      }
    });
  }
}
