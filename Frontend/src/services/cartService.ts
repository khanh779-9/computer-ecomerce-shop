import { apiClient, ApiError } from './apiClient';

export interface BackendCartItem {
  id: number;
  productId: number;
  sku: string;
  name: string;
  brand: string;
  category: string;
  price: number;
  oldPrice?: number;
  art: string;
  tint: string;
  stock: number;
  quantity: number;
  subtotal: number;
}

export interface BackendCart {
  id: number;
  items: BackendCartItem[];
  totalItems: number;
  totalPrice: number;
}

function message(error: unknown, fallback: string): string {
  return error instanceof ApiError ? error.message : fallback;
}

/** Cart ownership is resolved by the API from the bearer token or HttpOnly cookie. */
export async function fetchCart(): Promise<BackendCart> {
  try {
    return await apiClient.get<BackendCart>('/api/cart');
  } catch (error) {
    throw new Error(message(error, 'Không thể tải giỏ hàng'));
  }
}

export async function addCartItem(productId: number, quantity: number): Promise<BackendCart> {
  try {
    return await apiClient.post<BackendCart>('/api/cart/items', { productId, quantity });
  } catch (error) {
    throw new Error(message(error, 'Không thể thêm sản phẩm vào giỏ'));
  }
}

export async function updateCartItemQty(productId: number, quantity: number): Promise<BackendCart> {
  try {
    return await apiClient.put<BackendCart>(`/api/cart/items/${productId}`, undefined, {
      params: { quantity },
    });
  } catch (error) {
    throw new Error(message(error, 'Không thể cập nhật số lượng'));
  }
}

export async function removeCartItem(productId: number): Promise<BackendCart> {
  try {
    return await apiClient.delete<BackendCart>(`/api/cart/items/${productId}`);
  } catch (error) {
    throw new Error(message(error, 'Không thể xóa sản phẩm'));
  }
}

export async function clearBackendCart(): Promise<void> {
  try {
    await apiClient.delete<void>('/api/cart');
  } catch (error) {
    throw new Error(message(error, 'Không thể xóa giỏ hàng'));
  }
}
