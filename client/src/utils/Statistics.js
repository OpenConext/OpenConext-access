// The stats API returns count_user_id and distinct_count_user_id as separate rows sharing the same
// grouping key (e.g. one row per sp_entity_id for logins, another for unique users) instead of one
// combined row per key - merge them so each entity appears exactly once with both metrics.
// Time-keyed rows are sorted chronologically: a bucket present in only the second metric's rows
// (e.g. August with unique users but no logins) would otherwise be appended after all the others.
export const mergeMetricRows = (rows, keyField) => {
    const merged = new Map();
    (rows || []).forEach(row => {
        const key = row[keyField] ?? "";
        const existing = merged.get(key);
        merged.set(key, existing ? {
            ...existing,
            ...row,
            count_user_id: (existing.count_user_id || 0) + (row.count_user_id || 0),
            distinct_count_user_id: (existing.distinct_count_user_id || 0) + (row.distinct_count_user_id || 0),
        } : {...row});
    });
    const result = Array.from(merged.values());
    if (keyField === "time") {
        result.sort((a, b) => (Number(a.time) || 0) - (Number(b.time) || 0));
    }
    return result;
}
