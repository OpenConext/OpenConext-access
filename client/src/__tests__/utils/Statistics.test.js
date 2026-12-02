import {expect, test} from "vitest";
import {mergeMetricRows} from "../../utils/Statistics.js";

const AUG = 1785542400000;
const SEP = 1788220800000;
const OCT = 1790812800000;

test("Merge time rows and sort chronologically when a bucket only exists in the second metric", () => {
    const rows = [
        {count_user_id: 1004, time: SEP},
        {count_user_id: 1235, time: OCT},
        {distinct_count_user_id: 19, time: AUG},
        {distinct_count_user_id: 115, time: SEP},
        {distinct_count_user_id: 120, time: OCT},
    ];
    const merged = mergeMetricRows(rows, "time");
    expect(merged.map(r => r.time)).toEqual([AUG, SEP, OCT]);
    expect(merged[0]).toEqual({distinct_count_user_id: 19, time: AUG});
    expect(merged[1]).toEqual({count_user_id: 1004, distinct_count_user_id: 115, time: SEP});
});

test("Merge non-time rows keeps insertion order", () => {
    const rows = [
        {count_user_id: 5, sp_entity_id: "b"},
        {count_user_id: 3, sp_entity_id: "a"},
        {distinct_count_user_id: 2, sp_entity_id: "b"},
    ];
    const merged = mergeMetricRows(rows, "sp_entity_id");
    expect(merged.map(r => r.sp_entity_id)).toEqual(["b", "a"]);
    expect(merged[0].distinct_count_user_id).toBe(2);
});

test("Merge handles empty input", () => {
    expect(mergeMetricRows(undefined, "time")).toEqual([]);
});
