from pydantic import BaseModel
from typing import Optional


class BookingCreate(BaseModel):
    userId: str
    itemType: str
    itemName: str
    quantity: int
    unitPrice: float


class BookingResponse(BaseModel):
    id: Optional[int] = None
    bookingRef: str
    userId: str
    itemType: str
    itemName: str
    quantity: int
    unitPrice: float
    totalAmount: float
    status: str
