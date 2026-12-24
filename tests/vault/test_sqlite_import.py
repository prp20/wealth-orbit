from __future__ import annotations

import sys
from pathlib import Path
from uuid import UUID

import pytest
from sqlalchemy import select
from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "portfolio-service"))

from backend.models import Asset, AssetStatus, AssetType, Base, Holding, Portfolio, Transaction, User
from backend.vault.schema import AssetSnapshot, HoldingSnapshot, PortfolioSnapshot, TransactionSnapshot
from backend.vault.sqlite_import import import_snapshot_into_sqlite


@pytest.mark.asyncio
async def test_import_snapshot_replaces_sqlite_ledger():
    engine = create_async_engine("sqlite+aiosqlite:///:memory:")
    async with engine.begin() as connection:
        await connection.run_sync(Base.metadata.create_all)
    factory = async_sessionmaker(engine, expire_on_commit=False)
    async with factory() as db:
        user = User()
        db.add(user)
        await db.flush()
        portfolio = Portfolio(user_id=user.user_id)
        db.add(portfolio)
        await db.commit()
        snapshot = PortfolioSnapshot(
            schema_version=1,
            exported_at="2026-12-24T00:00:00+00:00",
            portfolio_id=str(portfolio.portfolio_id),
            assets=[
                AssetSnapshot(
                    asset_id="aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                    asset_type="STOCK",
                    external_id="RELIANCE",
                    asset_name="Reliance",
                    investment_class="EQUITY",
                    status="ACTIVE",
                )
            ],
            transactions=[
                TransactionSnapshot(
                    transaction_id="bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                    asset_id="aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                    transaction_type="BUY",
                    quantity="10",
                    price_per_unit="1200",
                    transaction_amount="12000",
                    transaction_date="2026-12-02",
                )
            ],
            holdings=[
                HoldingSnapshot(
                    holding_id="cccccccc-cccc-cccc-cccc-cccccccccccc",
                    asset_id="aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                    current_quantity="10",
                    invested_amount="12000",
                    average_cost_per_unit="1200",
                )
            ],
        )
        await import_snapshot_into_sqlite(db, portfolio.portfolio_id, snapshot)
        holdings = (await db.execute(select(Holding))).scalars().all()
        txs = (await db.execute(select(Transaction))).scalars().all()
        assert len(holdings) == 1
        assert holdings[0].current_quantity == 10
        assert len(txs) == 1
        assert txs[0].transaction_id == UUID("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb")
    await engine.dispose()


@pytest.mark.asyncio
async def test_import_snapshot_drops_leftover_assets():
    engine = create_async_engine("sqlite+aiosqlite:///:memory:")
    async with engine.begin() as connection:
        await connection.run_sync(Base.metadata.create_all)
    factory = async_sessionmaker(engine, expire_on_commit=False)
    async with factory() as db:
        user = User()
        db.add(user)
        await db.flush()
        portfolio = Portfolio(user_id=user.user_id)
        db.add(portfolio)
        leftover = Asset(
            asset_type=AssetType.STOCK,
            external_id="OLD",
            asset_name="Old Co",
            investment_class="EQUITY",
            status=AssetStatus.ACTIVE,
        )
        db.add(leftover)
        await db.commit()
        snapshot = PortfolioSnapshot(
            schema_version=1,
            exported_at="2026-12-24T00:00:00+00:00",
            portfolio_id=str(portfolio.portfolio_id),
            assets=[
                AssetSnapshot(
                    asset_id="aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                    asset_type="STOCK",
                    external_id="RELIANCE",
                    asset_name="Reliance",
                    investment_class="EQUITY",
                    status="ACTIVE",
                )
            ],
            transactions=[],
            holdings=[],
        )
        await import_snapshot_into_sqlite(db, portfolio.portfolio_id, snapshot)
        assets = (await db.execute(select(Asset))).scalars().all()
        assert [asset.external_id for asset in assets] == ["RELIANCE"]
    await engine.dispose()
