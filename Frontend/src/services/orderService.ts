import { apiClient } from './apiClient';

export interface OrderItemRequest {
  productId: number;
  quantity: number;
}

export interface CreateOrderRequest {
  recipientName: string;
  phone: string;
  address: string;
  note?: string;
  voucherCode?: string;
  paymentMethod: string;
  items: OrderItemRequest[];
}

export interface OrderItemResponse {
  id: number;
  productId: number;
  productName: string;
  unitPrice: number;
  quantity: number;
  total: number;
}

export interface OrderResponse {
  id: number;
  status: string;
  paymentMethod: string;
  recipientName: string;
  phone: string;
  address: string;
  note?: string;
  voucherCode?: string;
  discountAmount: number;
  subtotal: number;
  shippingFee: number;
  total: number;
  createdAt: string;
  items: OrderItemResponse[];
  /** Signed token for guest order/payment access; omitted for authenticated owners. */
  accessToken?: string;
}

interface PagedOrderResponse {
  content?: OrderResponse[];
}

export async function createOrder(req: CreateOrderRequest, idempotencyKey: string): Promise<OrderResponse> {
  return apiClient.post<OrderResponse>('/api/orders', req, {
    headers: { 'Idempotency-Key': idempotencyKey },
  });
}

export async function fetchOrderById(id: number, accessToken?: string): Promise<OrderResponse> {
  return apiClient.get<OrderResponse>(
    `/api/orders/${id}`,
    undefined,
    accessToken
      ? { headers: { 'X-Order-Access-Token': accessToken } }
      : undefined,
  );
}

export async function fetchOrders(): Promise<OrderResponse[]> {
  const response = await apiClient.get<OrderResponse[] | PagedOrderResponse>('/api/orders');
  return Array.isArray(response) ? response : response.content ?? [];
}

export async function updateOrderStatus(orderId: number, status: string): Promise<OrderResponse> {
  return apiClient.patch<OrderResponse>(`/api/orders/${orderId}/status`, { status });
}

export async function deleteOrder(orderId: number): Promise<void> {
  await apiClient.delete(`/api/orders/${orderId}`);
}
