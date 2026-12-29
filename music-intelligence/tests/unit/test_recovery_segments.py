from __future__ import annotations

from music_intelligence.recovery.segments import notebook_segment_starts, notebook_segment_windows


def test_notebook_start_rule_uses_duration_minus_segment() -> None:
    starts = notebook_segment_starts(182.21825)
    assert [round(value, 2) for value in starts] == [17.72, 53.17, 88.61, 124.05, 159.50]


def test_start_sample_truncates_toward_zero() -> None:
    windows = notebook_segment_windows("acdc", 182.21825)
    assert windows[0].start_sample == int(windows[0].start_seconds * 24000)
    assert windows[0].end_sample - windows[0].start_sample == 120000
