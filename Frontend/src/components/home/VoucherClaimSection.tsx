import { useState, useEffect } from 'react';
import { fetchActiveVouchers, type Voucher } from '../../services/voucherService';
import { useToast } from '../../stores/toastStore';
import { formatVnd } from '../../lib/cart';
import { Ticket, Copy, Check } from 'lucide-react';

const FALLBACK_VOUCHERS: Voucher[] = [
  {
    id: 1,
    code: 'TECHZONE50',
    description: 'Giảm ngay 50.000đ cho đơn hàng linh kiện & phụ kiện từ 500K',
    discountAmount: 50000,
    discountPercent: 0,
    minOrderAmount: 500000,
    isFreeShip: false,
    isActive: true,
  },
  {
    id: 2,
    code: 'FREESHIP',
    description: 'Miễn phí vận chuyển hỏa tốc 2H cho mọi đơn hàng từ 1.000.000đ',
    discountAmount: 30000,
    discountPercent: 0,
    minOrderAmount: 1000000,
    isFreeShip: true,
    isActive: true,
  },
  {
    id: 3,
    code: 'VIPGAMING',
    description: 'Giảm ngay 200.000đ khi sắm Laptop Gaming hoặc Build PC từ 15 triệu',
    discountAmount: 200000,
    discountPercent: 0,
    minOrderAmount: 15000000,
    isFreeShip: false,
    isActive: true,
  },
  {
    id: 4,
    code: 'VNPAYTECH',
    description: 'Hoàn tiền 5% tối đa 100.000đ khi thanh toán qua Cổng VNPay-QR',
    discountAmount: 100000,
    discountPercent: 5,
    minOrderAmount: 2000000,
    isFreeShip: false,
    isActive: true,
  },
];

export function VoucherClaimSection() {
  const [vouchers, setVouchers] = useState<Voucher[]>(FALLBACK_VOUCHERS);
  const [copiedCode, setCopiedCode] = useState<string | null>(null);
  const toast = useToast();

  useEffect(() => {
    fetchActiveVouchers()
      .then((data) => {
        if (data && data.length > 0) {
          setVouchers(data);
        }
      })
      .catch(() => {
        // Use fallback coupons
      });
  }, []);

  const handleCopy = (code: string) => {
    navigator.clipboard.writeText(code);
    setCopiedCode(code);
    toast.success(`Đã sao chép mã giảm giá: "${code}"! Áp dụng khi thanh toán.`);
    setTimeout(() => {
      setCopiedCode(null);
    }, 3000);
  };

  return (
    <section className="tz-section">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <Ticket className="h-[18px] w-[18px] text-brand" strokeWidth={1.75} />
          <h2 className="tz-section-title">Mã giảm giá</h2>
          <span className="hidden text-xs text-stone-500 sm:inline">
            · Sao chép mã và áp dụng khi thanh toán
          </span>
        </div>
      </div>

      <div className="mt-4 grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
        {vouchers.map((v) => {
          const isCopied = copiedCode === v.code;
          return (
            <div
              key={v.id || v.code}
              className="flex flex-col justify-between rounded-card border border-dashed border-stone-300 bg-stone-50/60 p-3.5"
            >
              <div>
                <div className="flex items-center justify-between gap-2">
                  <span className="rounded border border-stone-200 bg-white px-2 py-0.5 font-mono text-[13px] font-semibold tracking-wide text-stone-900">
                    {v.code}
                  </span>
                  <span className="text-[11px] font-medium text-brand">
                    {v.isFreeShip ? 'Miễn phí vận chuyển' : `Giảm ${formatVnd(v.discountAmount)}`}
                  </span>
                </div>

                <p className="mt-2 line-clamp-2 text-xs font-medium leading-snug text-stone-700">
                  {v.description}
                </p>
                <p className="mt-1 text-[11px] text-stone-500">
                  Đơn tối thiểu {formatVnd(v.minOrderAmount)}
                </p>
              </div>

              <div className="mt-3 flex items-center justify-between border-t border-dashed border-stone-300 pt-2.5">
                <span className="text-[11px] text-stone-400">Trong tháng này</span>
                <button
                  onClick={() => handleCopy(v.code)}
                  className={`flex h-7 items-center gap-1 rounded-md px-2.5 text-xs font-medium transition-colors ${
                    isCopied
                      ? 'bg-emerald-600 text-white'
                      : 'bg-stone-900 text-white hover:bg-stone-800'
                  }`}
                >
                  {isCopied ? (
                    <>
                      <Check className="h-3.5 w-3.5" />
                      <span>Đã chép</span>
                    </>
                  ) : (
                    <>
                      <Copy className="h-3.5 w-3.5" />
                      <span>Sao chép</span>
                    </>
                  )}
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
}
