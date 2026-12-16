import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  AccountantDashboard,
  AccountantClientAccess,
  AuditLog,
  BankTransaction,
  BnbAnnualAccountsLookup,
  CompanyRegistryCompany,
  CompanyRegistryImportResult,
  CreateEnterpriseRequest,
  Enterprise,
  FinancialSnapshot,
  User,
  ValidationDecision,
  VigilanceResult
} from './models';

const API_URL = 'http://localhost:8080';

export type ExpenseKind = 'ACHAT' | 'VENTE' | 'AVOIR_ACHAT' | 'AVOIR_VENTE';

export interface MonthlyExpense {
  id: number;
  date: string;
  description: string;
  amount: number;
  originalName: string | null;
  status: 'TRANSMIS' | 'A_COMPLETER' | 'VALIDE';
  reviewNote: string | null;
  kind: ExpenseKind;
  vatBase: number | null;
  vatAmount: number | null;
  deductibleVat: number | null;
  vatRevision: number;
}

interface VatTotals {
  base: number;
  invoicedVat: number;
  confirmedDeduction: number;
}

export interface VatSummary {
  start: string;
  end: string;
  sales: VatTotals;
  purchases: VatTotals;
  missingAmounts: number;
  missingOriginals: number;
  deductionToReview: number;
  documentsToReview: number;
  documents: MonthlyExpense[];
}

export interface MonthlyExpenseEvent {
  type: string;
  note: string | null;
  time: string;
}

export interface BnbFinancialHealth {
  reference: string;
  periodStart: string | null;
  periodEnd: string | null;
  model: string;
  pdfUrl: string;
  methodVersion: string;
  score: number | null;
  indicators: {
    key: string;
    numeratorCode: string;
    numerator: number | null;
    denominatorCode: string;
    denominator: number | null;
    percent: number | null;
    points: number | null;
    scale: { percent: number; points: number }[];
    unavailableReason: string | null;
  }[];
}

@Injectable({ providedIn: 'root' })
export class SaveFundsApiService {
  constructor(private readonly http: HttpClient) {}

  calculateBnbFinancialHealth(companyId: number): Observable<BnbFinancialHealth> {
    return this.http.post<BnbFinancialHealth>(
      `${API_URL}/api/v1/companies/${companyId}/bnb/annual-accounts/financial-health`, {}
    );
  }

  listMonthlyExpenses(companyId: number, month: string): Observable<MonthlyExpense[]> {
    return this.http.get<MonthlyExpense[]>(this.monthlyExpensesUrl(companyId), { params: { month } });
  }

  getVatSummary(companyId: number, month: string, quarter: boolean): Observable<VatSummary> {
    return this.http.get<VatSummary>(`${this.monthlyExpensesUrl(companyId)}/vat-summary`, {
      params: { month, quarter }
    });
  }

  updateExpenseVat(companyId: number, expense: MonthlyExpense, kind: ExpenseKind,
                   base: number | null, vat: number | null): Observable<void> {
    return this.http.put<void>(`${this.monthlyExpensesUrl(companyId)}/${expense.id}/vat`, {
      kind, base, vat, revision: expense.vatRevision
    });
  }

  addMonthlyExpense(companyId: number, data: FormData): Observable<void> {
    return this.http.post<void>(this.monthlyExpensesUrl(companyId), data);
  }

  completeMonthlyExpense(companyId: number, id: number, data: FormData): Observable<void> {
    return this.http.post<void>(`${this.monthlyExpensesUrl(companyId)}/${id}/complete`, data);
  }

  reviewMonthlyExpense(companyId: number, expense: MonthlyExpense, status: string, note: string,
                       deductibleVat: number | null): Observable<void> {
    return this.http.put<void>(`${this.monthlyExpensesUrl(companyId)}/${expense.id}/review`, {
      status, note, deductibleVat, vatRevision: expense.vatRevision
    });
  }

  monthlyExpenseHistory(companyId: number, id: number): Observable<MonthlyExpenseEvent[]> {
    return this.http.get<MonthlyExpenseEvent[]>(`${this.monthlyExpensesUrl(companyId)}/${id}/history`);
  }

  downloadExpenseOriginal(companyId: number, id: number): Observable<Blob> {
    return this.http.get(`${this.monthlyExpensesUrl(companyId)}/${id}/original`, { responseType: 'blob' });
  }

  exportMonthlyExpenses(companyId: number, month: string): Observable<Blob> {
    return this.http.get(`${this.monthlyExpensesUrl(companyId)}/export`, { params: { month }, responseType: 'blob' });
  }

  private monthlyExpensesUrl(companyId: number): string {
    return `${API_URL}/api/v1/companies/${companyId}/monthly-expenses`;
  }

  getEnterpriseByUser(userId: number): Observable<Enterprise> {
    return this.http.get<Enterprise>(`${API_URL}/api/v1/companies/user/${userId}`);
  }

  getMyEnterprises(): Observable<Enterprise[]> {
    return this.http.get<Enterprise[]>(`${API_URL}/api/v1/companies/me`);
  }

  createEnterprise(request: CreateEnterpriseRequest): Observable<Enterprise> {
    return this.http.post<Enterprise>(`${API_URL}/api/v1/companies`, request);
  }

  updateEnterprise(enterpriseId: number, request: Partial<CreateEnterpriseRequest>): Observable<Enterprise> {
    return this.http.put<Enterprise>(`${API_URL}/api/v1/companies/${enterpriseId}`, request);
  }

  deleteEnterprise(enterpriseId: number): Observable<void> {
    return this.http.delete<void>(`${API_URL}/api/v1/companies/${enterpriseId}`);
  }

  searchCompanyRegistry(query: string): Observable<CompanyRegistryCompany[]> {
    return this.http.get<CompanyRegistryCompany[]>(`${API_URL}/api/v1/company-registry/search`, {
      params: { query }
    });
  }

  findCompanyRegistryByNumber(enterpriseNumber: string): Observable<CompanyRegistryCompany> {
    return this.http.get<CompanyRegistryCompany>(`${API_URL}/api/v1/company-registry/${encodeURIComponent(enterpriseNumber)}`);
  }

  importCompanyRegistry(file: File): Observable<CompanyRegistryImportResult> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<CompanyRegistryImportResult>(`${API_URL}/api/v1/company-registry/import`, formData);
  }

  createEnterpriseFromRegistry(company: CompanyRegistryCompany, ownershipDeclarationAccepted: boolean): Observable<Enterprise> {
    return this.http.post<Enterprise>(`${API_URL}/api/v1/companies/from-registry`, {
      enterpriseNumber: company.enterpriseNumber,
      name: company.name,
      legalForm: company.legalForm,
      status: company.status,
      address: company.address,
      postalCode: company.postalCode,
      city: company.city,
      naceCode: company.naceCode,
      source: company.source,
      active: company.active,
      activityLabel: company.activityLabel,
      ownershipDeclarationAccepted
    });
  }

  searchBnbAnnualAccounts(enterpriseId: number): Observable<BnbAnnualAccountsLookup> {
    return this.http.post<BnbAnnualAccountsLookup>(
      `${API_URL}/api/v1/companies/${enterpriseId}/bnb/annual-accounts/search`,
      {}
    );
  }

  getLatestBnbAnnualAccounts(enterpriseId: number): Observable<BnbAnnualAccountsLookup> {
    return this.http.get<BnbAnnualAccountsLookup>(
      `${API_URL}/api/v1/companies/${enterpriseId}/bnb/annual-accounts/latest`
    );
  }

  importLatestBnbAnnualAccounts(enterpriseId: number): Observable<FinancialSnapshot> {
    return this.http.post<FinancialSnapshot>(
      `${API_URL}/api/v1/companies/${enterpriseId}/bnb/annual-accounts/import-latest`,
      {}
    );
  }

  createMockSnapshot(enterpriseId: number, source: 'mock-bank' | 'mock-balance-sheet'): Observable<FinancialSnapshot> {
    return this.http.post<FinancialSnapshot>(
      `${API_URL}/api/v1/companies/${enterpriseId}/financial-snapshots/${source}`,
      {}
    );
  }

  getLatestSnapshot(enterpriseId: number): Observable<FinancialSnapshot> {
    return this.http.get<FinancialSnapshot>(
      `${API_URL}/api/v1/companies/${enterpriseId}/financial-snapshots/latest`
    );
  }

  getFinancialSnapshots(enterpriseId: number): Observable<FinancialSnapshot[]> {
    return this.http.get<FinancialSnapshot[]>(
      `${API_URL}/api/v1/companies/${enterpriseId}/financial-snapshots`
    );
  }

  getConsolidatedSnapshot(enterpriseId: number): Observable<FinancialSnapshot> {
    return this.http.get<FinancialSnapshot>(
      `${API_URL}/api/v1/companies/${enterpriseId}/financial-snapshots/consolidated`
    );
  }

  importBankCsv(enterpriseId: number, file: File): Observable<FinancialSnapshot> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<FinancialSnapshot>(
      `${API_URL}/api/v1/companies/${enterpriseId}/financial-snapshots/import-bank-csv`,
      formData
    );
  }

  importAccountingCsv(enterpriseId: number, file: File): Observable<FinancialSnapshot> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<FinancialSnapshot>(
      `${API_URL}/api/v1/companies/${enterpriseId}/financial-snapshots/import-accounting-csv`,
      formData
    );
  }

  getBankTransactions(enterpriseId: number): Observable<BankTransaction[]> {
    return this.http.get<BankTransaction[]>(
      `${API_URL}/api/v1/companies/${enterpriseId}/financial-snapshots/bank-transactions`
    );
  }

  simulateDecision(enterpriseId: number, amount: number, type = 'RETRAIT_DIRIGEANT', forcedSource?: string): Observable<VigilanceResult> {
    return this.http.post<VigilanceResult>(
      `${API_URL}/api/v1/companies/${enterpriseId}/financial-snapshots/simulate`,
      { type, amount, forcedSource: forcedSource || null }
    );
  }

  getAuditLogs(enterpriseId: number): Observable<AuditLog[]> {
    return this.http.get<AuditLog[]>(`${API_URL}/api/v1/companies/${enterpriseId}/audit-logs`);
  }

  getAccountantCompanyAuditLogs(enterpriseId: number): Observable<AuditLog[]> {
    return this.http.get<AuditLog[]>(`${API_URL}/api/v1/accountants/companies/${enterpriseId}/audit-logs`);
  }

  getAccountantDashboard(): Observable<AccountantDashboard> {
    return this.http.get<AccountantDashboard>(`${API_URL}/api/v1/accountants/me/dashboard`);
  }

  requestAccountantClientAccess(enterpriseNumber: string, requestNote: string): Observable<AccountantClientAccess> {
    return this.http.post<AccountantClientAccess>(`${API_URL}/api/v1/accountants/client-access-requests`, {
      enterpriseNumber,
      requestNote
    });
  }

  getAccountantClientAccessRequests(): Observable<AccountantClientAccess[]> {
    return this.http.get<AccountantClientAccess[]>(`${API_URL}/api/v1/accountants/client-access-requests`);
  }

  decideAccountantClientAccess(accessId: number, status: 'ACTIVE' | 'REJECTED' | 'REVOKED', responseNote = ''): Observable<AccountantClientAccess> {
    return this.http.put<AccountantClientAccess>(`${API_URL}/api/v1/accountants/client-access-requests/${accessId}/decision`, {
      status,
      responseNote
    });
  }

  requestAccountantAdvice(enterpriseId: number, decisionType: string, requestedAmount: number, comment: string): Observable<ValidationDecision> {
    return this.http.post<ValidationDecision>(`${API_URL}/api/v1/accountants/companies/${enterpriseId}/validation-requests`, {
      decisionType,
      requestedAmount,
      comment
    });
  }

  getAccountantValidationRequests(enterpriseId: number): Observable<ValidationDecision[]> {
    return this.http.get<ValidationDecision[]>(`${API_URL}/api/v1/accountants/companies/${enterpriseId}/validation-requests`);
  }

  getCompanyValidationRequests(enterpriseId: number): Observable<ValidationDecision[]> {
    return this.http.get<ValidationDecision[]>(`${API_URL}/api/v1/accountants/companies/${enterpriseId}/validation-requests`);
  }

  decideValidationRequest(
    validationId: number,
    status: ValidationDecision['status'],
    conditionText = '',
    comment = ''
  ): Observable<ValidationDecision> {
    return this.http.put<ValidationDecision>(`${API_URL}/api/v1/accountants/validation-requests/${validationId}/decision`, {
      status,
      conditionText,
      comment
    });
  }

  updateUser(userId: number, request: Partial<User>): Observable<User> {
    return this.http.put<User>(`${API_URL}/api/v1/users/${userId}`, request);
  }

  getUsers(): Observable<User[]> {
    return this.http.get<User[]>(`${API_URL}/api/v1/users`);
  }

  deleteUser(userId: number): Observable<void> {
    return this.http.delete<void>(`${API_URL}/api/v1/users/${userId}`);
  }
}
