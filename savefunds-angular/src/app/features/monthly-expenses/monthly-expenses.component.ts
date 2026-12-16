import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, DestroyRef, inject, input, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { ExpenseKind, MonthlyExpense, MonthlyExpenseEvent, SaveFundsApiService, VatSummary } from '../../core/savefunds-api.service';

@Component({
  selector: 'sf-monthly-expenses',
  imports: [FormsModule, DatePipe, CurrencyPipe],
  templateUrl: './monthly-expenses.component.html',
  styleUrl: './monthly-expenses.component.css'
})
export class MonthlyExpensesComponent implements OnInit {
  readonly companyId = input.required<number>();
  readonly companyName = input.required<string>();
  readonly accountant = input(false);
  readonly summary = signal<VatSummary | null>(null);
  readonly month = signal(this.localDate().slice(0, 7));
  readonly items = computed(() => this.summary()?.documents.filter(item => item.date.startsWith(this.month() + '-')) ?? []);
  readonly missingCount = computed(() => this.items().filter(item => item.originalName === null).length);
  readonly pendingCount = computed(() => this.items().filter(item => item.status === 'A_COMPLETER').length);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly selected = signal<MonthlyExpense | null>(null);
  readonly history = signal<MonthlyExpenseEvent[] | null>(null);
  readonly labels: Record<string, string> = {
    TRANSMIS: 'Transmis', A_COMPLETER: 'À compléter', VALIDE: 'Validé par le comptable', COMPLETE: 'Complété',
    TVA_MODIFIEE: 'Données TVA modifiées', DEDUCTION_CONFIRMEE: 'Déduction confirmée'
  };
  readonly kinds: { value: ExpenseKind; label: string }[] = [
    { value: 'ACHAT', label: 'Achat' },
    { value: 'VENTE', label: 'Vente' },
    { value: 'AVOIR_ACHAT', label: 'Note de crédit sur achat' },
    { value: 'AVOIR_VENTE', label: 'Note de crédit sur vente' }
  ];
  quarter = false;
  date = this.localDate();
  description = '';
  amount: number | null = null;
  kind: ExpenseKind = 'ACHAT';
  vatBase: number | null = null;
  vatAmount: number | null = null;
  editKind: ExpenseKind = 'ACHAT';
  editBase: number | null = null;
  editVat: number | null = null;
  deductibleVat: number | null = null;
  note = '';
  replacement: HTMLInputElement | null = null;

  private readonly api = inject(SaveFundsApiService);
  private readonly destroyRef = inject(DestroyRef);

  ngOnInit(): void {
    this.load();
  }

  changeMonth(month: string): void {
    if (!/^\d{4}-\d{2}$/.test(month)) {
      return;
    }
    this.month.set(month);
    this.date = month + '-01';
    this.load();
  }

  changePeriod(quarter: boolean): void {
    this.quarter = quarter;
    this.load();
  }

  add(fileInput: HTMLInputElement): void {
    if (this.amount === null || !this.date.startsWith(this.month() + '-')) {
      this.error.set('Choisissez une date dans le mois sélectionné et indiquez un montant.');
      return;
    }
    const data = this.document(fileInput);
    data.set('date', this.date);
    data.set('description', this.description);
    data.set('amount', String(this.amount));
    data.set('kind', this.kind);
    if (this.vatBase !== null) {
      data.set('vatBase', String(this.vatBase));
    }
    if (this.vatAmount !== null) {
      data.set('vatAmount', String(this.vatAmount));
    }
    this.run(this.api.addMonthlyExpense(this.companyId(), data), () => {
      this.description = '';
      this.amount = null;
      this.vatBase = null;
      this.vatAmount = null;
      fileInput.value = '';
      this.load();
    });
  }

  select(expense: MonthlyExpense): void {
    const month = expense.date.slice(0, 7);
    if (month !== this.month()) {
      this.month.set(month);
      this.date = month + '-01';
    }
    this.selected.set(expense);
    this.editKind = expense.kind;
    this.editBase = expense.vatBase;
    this.editVat = expense.vatAmount;
    this.deductibleVat = expense.deductibleVat;
    this.note = '';
    this.replacement = null;
    this.history.set(null);
    this.run(this.api.monthlyExpenseHistory(this.companyId(), expense.id), events => this.history.set(events));
  }

  updateVat(expense: MonthlyExpense): void {
    this.run(this.api.updateExpenseVat(this.companyId(), expense, this.editKind, this.editBase, this.editVat),
      () => this.load());
  }

  isPurchase(expense: MonthlyExpense): boolean {
    return expense.kind === 'ACHAT' || expense.kind === 'AVOIR_ACHAT';
  }

  kindLabel(kind: ExpenseKind): string {
    return this.kinds.find(item => item.value === kind)?.label ?? kind;
  }

  complete(expense: MonthlyExpense, fileInput: HTMLInputElement | null): void {
    const data = this.document(fileInput);
    data.set('note', this.note);
    this.run(this.api.completeMonthlyExpense(this.companyId(), expense.id, data), () => this.load());
  }

  review(expense: MonthlyExpense, status: string): void {
    this.run(this.api.reviewMonthlyExpense(this.companyId(), expense, status, this.note,
      status === 'VALIDE' ? this.deductibleVat : null), () => this.load());
  }

  download(expense: MonthlyExpense): void {
    this.run(this.api.downloadExpenseOriginal(this.companyId(), expense.id),
      blob => this.save(blob, expense.originalName ?? 'justificatif'));
  }

  export(): void {
    this.run(this.api.exportMonthlyExpenses(this.companyId(), this.month()),
      blob => this.save(blob, 'savefunds-' + this.month() + '.zip'));
  }

  private load(): void {
    this.summary.set(null);
    this.selected.set(null);
    this.run(this.api.getVatSummary(this.companyId(), this.month(), this.quarter), summary => this.summary.set(summary));
  }

  private run<T>(request: Observable<T>, onSuccess: (value: T) => void): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: value => {
        this.busy.set(false);
        onSuccess(value);
      },
      error: response => {
        this.busy.set(false);
        this.error.set(response.error?.message || 'Impossible de terminer cette action.');
      }
    });
  }

  private document(input: HTMLInputElement | null): FormData {
    const data = new FormData();
    const file = input?.files?.item(0);
    if (file) {
      data.set('file', file);
    }
    return data;
  }

  private save(blob: Blob, name: string): void {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = name;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  private localDate(): string {
    const date = new Date();
    return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
  }
}
