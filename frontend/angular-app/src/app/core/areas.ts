import { Role } from './api';

export const areas = [
  {
    role: 'PROCUREMENT_EXECUTIVE',
    path: 'procurement',
    title: 'Procurement',
    icon: 'box',
    scope: 'Investigate delivery discrepancies and coordinate supplier follow-ups.',
    constraint:
      'Warehouse receipts provide evidence of delivery. Supplier confirmations alone do not establish receipt.',
  },
  {
    role: 'WAREHOUSE_MANAGER',
    path: 'warehouse',
    title: 'Warehouse',
    icon: 'warehouse',
    scope: 'Record goods receipts, review discrepancies, and document corrections.',
    constraint:
      'Preserve the original receipt when recording a correction. Only valid, current receipts count toward delivery.',
  },
  {
    role: 'AUTHORIZED_FINANCE_USER',
    path: 'finance',
    title: 'Finance',
    icon: 'invoice',
    scope: 'Review invoice evidence for assigned invoices.',
    constraint:
      'Invoice decisions require an active assignment for that invoice. The finance role alone does not grant approval rights.',
  },
] as const satisfies readonly {
  role: Role;
  path: string;
  title: string;
  icon: string;
  scope: string;
  constraint: string;
}[];
