import type { components } from "@open-commerce/api-client";

export type FieldChange = components["schemas"]["FieldChange"];

export interface FieldChangesProps {
  changes: readonly FieldChange[];
  /** Display names by field; fields without a label are shown as they come from the API. */
  fieldLabels?: Readonly<Record<string, string>>;
}

const EMPTY_VALUE = "—";

function display(value: string | null | undefined) {
  return value == null || value === "" ? EMPTY_VALUE : value;
}

/** Field, before and after of each change; shared by the audit log and every record history. */
export function FieldChanges({ changes, fieldLabels = {} }: FieldChangesProps) {
  if (changes.length === 0) {
    return <p className="text-[13px] text-[var(--ink-tertiary)]">Sem alteração de campos.</p>;
  }

  return (
    <table className="w-full table-fixed text-left text-[13px]">
      <thead className="text-[12px] text-[var(--ink-tertiary)]">
        <tr>
          <th scope="col" className="w-1/3 py-1 pe-2 font-medium">Campo</th>
          <th scope="col" className="w-1/3 py-1 pe-2 font-medium">Antes</th>
          <th scope="col" className="w-1/3 py-1 font-medium">Depois</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-[var(--border-hairline)]">
        {changes.map((change) => (
          <tr key={change.field}>
            <th scope="row" className="py-1 pe-2 font-medium text-[var(--ink-secondary)] wrap-anywhere">
              {fieldLabels[change.field] ?? change.field}
            </th>
            <td className="py-1 pe-2 text-[var(--ink-secondary)] wrap-anywhere">{display(change.before)}</td>
            <td className="py-1 text-[var(--ink-primary)] wrap-anywhere">{display(change.after)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
