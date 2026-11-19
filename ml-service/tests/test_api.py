"""Kiểm thử API (FastAPI TestClient). Cần mô hình trong models/ cho các test chấm điểm; test lỗi 422 không cần."""
import pytest
from fastapi.testclient import TestClient

from app.main import MAX_TEXTS, app, state
from app.pipeline import models_available

needs_models = pytest.mark.skipif(not models_available(), reason="Chưa có file mô hình trong models/")


@pytest.fixture(scope="module")
def client():
    with TestClient(app) as c:      # vào with để chạy lifespan (nạp mô hình)
        yield c


@needs_models
def test_health_ok(client):
    r = client.get("/health")
    assert r.status_code == 200 and r.json()["status"] == "ok"


@needs_models
def test_classify_returns_one_result_per_text_in_order(client):
    r = client.post("/classify", json={"texts": ["You are an idiot", "Cảm ơn bạn nhiều nhé", "Thank you"]})
    assert r.status_code == 200
    body = r.json()
    assert body["modelVersion"]
    assert [x["label"] for x in body["results"]] == ["TOXIC", "OK", "OK"]
    assert [x["language"] for x in body["results"]] == ["en", "vi", "en"]


def test_classify_rejects_empty_list(client):
    assert client.post("/classify", json={"texts": []}).status_code == 422


def test_classify_rejects_too_many_texts(client):
    assert client.post("/classify", json={"texts": ["a"] * (MAX_TEXTS + 1)}).status_code == 422


def test_classify_rejects_wrong_shape(client):
    assert client.post("/classify", json={"texts": "not a list"}).status_code == 422
    assert client.post("/classify", json={}).status_code == 422


def test_503_when_models_not_loaded(client):
    saved = state["pipeline"]
    state["pipeline"] = None
    try:
        assert client.get("/health").status_code == 503
        assert client.post("/classify", json={"texts": ["hi"]}).status_code == 503
    finally:
        state["pipeline"] = saved
