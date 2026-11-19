"""Kiểm thử quy trình chấm điểm. Cần các file mô hình trong models/ (không nằm trong Git): thiếu thì bỏ qua cả file này."""
import pytest

from app.pipeline import MAX_CHARS, Pipeline, models_available, strip_vn

pytestmark = pytest.mark.skipif(not models_available(), reason="Chưa có file mô hình trong models/")


@pytest.fixture(scope="module")
def pipe():
    return Pipeline()


def test_strip_vn():
    assert strip_vn("Đừng nói ngu ngốc") == "Dung noi ngu ngoc"
    assert strip_vn("hello") == "hello"


def test_english_toxic_and_clean(pipe):
    toxic, clean = pipe.classify(["You are an idiot and nobody likes you.", "Thank you so much, this was really helpful!"])
    assert toxic["language"] == "en" and toxic["label"] == "TOXIC" and toxic["score"] > 0.9
    assert clean["language"] == "en" and clean["label"] == "OK" and clean["score"] < 0.1


def test_vietnamese_toxic_and_clean_with_and_without_accents(pipe):
    texts = ["Mày là đồ ngu, biến đi", "Cảm ơn bạn nhiều nhé", "dit me cai quy trinh", "cam on ban nhieu"]
    r = pipe.classify(texts)
    assert [x["language"] for x in r] == ["vi"] * 4
    assert [x["label"] for x in r] == ["TOXIC", "OK", "TOXIC", "OK"]


def test_order_and_count_are_preserved_for_mixed_languages(pipe):
    texts = ["Bạn thật là ngu ngốc", "Thank you", "dit me", "You are an idiot"]
    r = pipe.classify(texts)
    assert len(r) == 4
    assert [x["language"] for x in r] == ["vi", "en", "vi", "en"]


def test_blank_and_none_get_zero_score(pipe):
    r = pipe.classify(["", "   ", None])
    assert all(x["score"] == 0.0 and x["label"] == "OK" for x in r)


def test_very_long_text_is_truncated_not_rejected(pipe):
    r = pipe.classify(["idiot " * (MAX_CHARS * 2)])
    assert r[0]["label"] == "TOXIC"


def test_empty_list(pipe):
    assert pipe.classify([]) == []


def test_score_has_at_most_three_decimals(pipe):
    for x in pipe.classify(["You are an idiot", "Cảm ơn bạn"]):
        assert round(x["score"], 3) == x["score"] and 0.0 <= x["score"] <= 1.0
