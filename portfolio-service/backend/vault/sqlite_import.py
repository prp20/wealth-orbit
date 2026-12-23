from __future__ import annotations

from datetime import date
from decimal import Decimal
from uuid import UUID

from sqlalchemy import delete, select
from sqlalchemy.ext.asyncio import AsyncSession

from backend.models import Asset, AssetStatus, AssetType, Holding, Portfolio, Transaction, TransactionType
from backend.vault.schema import PortfolioSnapshot


async def import_snapshot_into_sqlite(session: AsyncSession, portfolio_id: UUID, snapshot: PortfolioSnapshot) -> None:
    """Replace local assets/transactions/holdings with a decrypted vault snapshot."""
    portfolio = await session.get(Portfolio, portfolio_id)
    if portfolio is None:
        raise ValueError("Local portfolio not found")

    await session.execute(delete(Holding).where(Holding.portfolio_id == portfolio_id))
    await session.execute(delete(Transaction).where(Transaction.portfolio_id == portfolio_id))
    await session.flush()

    assets_by_id: dict[str, Asset] = {}
    for item in snapshot.assets:
        asset_id = UUID(item.asset_id)
        asset = await session.get(Asset, asset_id)
        if asset is None:
            existing = await session.scalar(
                select(Asset).where(Asset.asset_type == AssetType(item.asset_type), Asset.external_id == item.external_id)
            )
            asset = existing
        if asset is None:
            asset = Asset(
                asset_id=asset_id,
                asset_type=AssetType(item.asset_type),
                external_id=item.external_id,
                asset_name=item.asset_name,
                investment_class=item.investment_class,
                status=AssetStatus(item.status),
            )
            session.add(asset)
        else:
            asset.asset_name = item.asset_name
            asset.investment_class = item.investment_class
            asset.status = AssetStatus(item.status)
        assets_by_id[item.asset_id] = asset
    await session.flush()

    for item in snapshot.transactions:
        asset = assets_by_id[item.asset_id]
        session.add(
            Transaction(
                transaction_id=UUID(item.transaction_id),
                portfolio_id=portfolio_id,
                asset_id=asset.asset_id,
                transaction_type=TransactionType(item.transaction_type),
                quantity=Decimal(item.quantity),
                price_per_unit=Decimal(item.price_per_unit),
                transaction_amount=Decimal(item.transaction_amount),
                transaction_date=date.fromisoformat(item.transaction_date),
                source_file=item.source_file,
                source_row=item.source_row,
            )
        )
    for item in snapshot.holdings:
        asset = assets_by_id[item.asset_id]
        session.add(
            Holding(
                holding_id=UUID(item.holding_id),
                portfolio_id=portfolio_id,
                asset_id=asset.asset_id,
                current_quantity=Decimal(item.current_quantity),
                invested_amount=Decimal(item.invested_amount),
                average_cost_per_unit=Decimal(item.average_cost_per_unit),
            )
        )
    await session.commit()
