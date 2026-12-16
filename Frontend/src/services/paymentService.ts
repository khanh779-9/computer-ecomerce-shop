import { apiClient, ApiError } from './apiClient';

export interface VNPayPaymentResponse {
  status: string;
  message: string;
  paymentUrl: string;
}

export interface VNPayCallbackResponse {
  status: string;
  message: string;
  orderId?: number;
  transactionNo?: string;
  bankCode?: string;
  amount?: number;
  responseCode?: string;
}

/** Initialize a stable, idempotent VNPay payment attempt. */
export async function createVNPayPayment(
  orderId: number,
  accessToken?: string,
  bankCode?: string,
  idempotencyKey = `vnpay-${crypto.randomUUID()}`,
): Promise<VNPayPaymentResponse> {
  try {
    return await apiClient.post<VNPayPaymentResponse>(
      '/api/payment/vnpay/create-payment',
      { orderId, bankCode, accessToken },
      { headers: { 'Idempotency-Key': idempotencyKey } },
    );
  } catch (error) {
    const message = error instanceof ApiError ? error.message : 'Không thể tạo phiên thanh toán VNPay';
    throw new Error(message);
  }
}

/** Verify a browser callback. The server remains authoritative for the order state. */
export async function verifyVNPayCallback(params: URLSearchParams): Promise<VNPayCallbackResponse> {
  const query: Record<string, string> = {};
  params.forEach((value, key) => {
    query[key] = value;
  });
  return apiClient.get<VNPayCallbackResponse>('/api/payment/vnpay/callback', query);
}
