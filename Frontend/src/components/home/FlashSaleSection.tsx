import { useNavigate } from 'react-router-dom';
import type { Product } from '../../types';
import { Art } from '../product/Art';
import { formatVnd } from '../../lib/cart';
import { useCart } from '../../stores/cartStore';
import { useToast } from '../../stores/toastStore';
import { Flame, ShoppingCart, ChevronRight } from 'lucide-react';

interface FlashSaleSectionProps {
  products: Product[];
}

export function FlashSaleSection({ products }: FlashSaleSectionProps) {
  const nav = useNavigate();
  const { add } = useCart();
  const toast = useToast();

  const flashProducts = products
    .filter((p) => p.old > p.price)
    .sort((a, b) => ((b.old - b.price) / b.old) - ((a.old - a.price) / a.old))
    .slice(0, 6);

  if (flashProducts.length === 0) return null;

  const handleQuickAdd = (e: React.MouseEvent, p: Product) => {
    e.stopPropagation();
    add(p);
    toast.success(`Đã thêm "${p.name}" vào giỏ hàng!`);
  };

  return (
    <section className="tz-section">
      <div className="flex flex-wrap items-center justify-between gap-3 pb-3">
        <div className="flex items-center gap-2">
          <Flame className="h-[18px] w-[18px] text-price" strokeWidth={1.75} />
          <h2 className="tz-section-title">Giá tốt hôm nay</h2>
          <span className="hidden text-xs text-stone-500 sm:inline">
            · Sản phẩm đang giảm giá, số lượng có hạn
          </span>
        </div>
        <button onClick={() => nav('/products')} className="tz-more-link">
          <span>Xem tất cả</span>
          <ChevronRight className="h-3.5 w-3.5" />
        </button>
      </div>

      <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-6">
        {flashProducts.map((p) => {
          const discountPercent = Math.round(((p.old - p.price) / p.old) * 100);
          return (
            <div
              key={p.id}
              onClick={() => nav(`/products/${p.id}`)}
              className="group flex cursor-pointer flex-col rounded-card border border-stone-200 bg-white p-2.5 transition-colors hover:border-stone-300"
            >
              <div className="relative flex aspect-square items-center justify-center rounded-md bg-stone-50/70 p-2">
                <span className="absolute left-1.5 top-1.5 rounded bg-price px-1.5 py-0.5 text-[11px] font-semibold leading-none text-white">
                  -{discountPercent}%
                </span>
                <div className="h-full w-full transition-transform duration-300 group-hover:scale-[1.03]">
                  <Art type={p.art} tint={p.tint} alt={p.name} />
                </div>
              </div>

              <div className="mt-2.5 flex flex-1 flex-col">
                <span className="text-[10px] font-medium uppercase tracking-wide text-stone-400">{p.brand}</span>
                <h3 className="mt-0.5 line-clamp-2 min-h-[32px] text-xs font-medium leading-snug text-stone-800 group-hover:text-brand">
                  {p.name}
                </h3>
                <div className="mt-1.5 flex flex-wrap items-baseline gap-x-1.5">
                  <span className="text-sm font-semibold text-price">{formatVnd(p.price)}</span>
                  <span className="text-[11px] text-stone-400 line-through">{formatVnd(p.old)}</span>
                </div>
                <div className="mt-1 text-[11px] text-stone-500">Đã bán {p.sold}</div>

                <button
                  onClick={(e) => handleQuickAdd(e, p)}
                  className="mt-2.5 flex h-8 w-full items-center justify-center gap-1.5 rounded-md border border-brand/40 bg-white text-[11px] font-medium text-brand transition-colors hover:bg-brand hover:text-white"
                >
                  <ShoppingCart className="h-3.5 w-3.5" strokeWidth={1.75} />
                  <span>Thêm vào giỏ</span>
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
}
