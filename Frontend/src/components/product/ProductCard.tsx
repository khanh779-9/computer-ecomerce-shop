import type { Product } from "../../types";
import { Art } from "./Art";
import { Stars } from "./Stars";
import { formatVnd } from "../../lib/cart";
import { useCompare } from "../../stores/compareStore";
import { useWishlist } from "../../stores/wishlistStore";
import { Eye, ShoppingCart, Scale, Heart } from "lucide-react";

interface ProductCardProps {
  p: Product;
  onView: (p: Product) => void;
  onAdd: (p: Product) => void;
  onQuickView?: (p: Product) => void;
}

export function ProductCard({
  p,
  onView,
  onAdd,
  onQuickView,
}: ProductCardProps) {
  const { toggle, has } = useCompare();
  const { toggle: toggleWishlist, has: hasWishlist } = useWishlist();
  const isCompared = has(p.id);
  const isFavorite = hasWishlist(p.id);
  const discountPercent =
    p.old > p.price ? Math.round(((p.old - p.price) / p.old) * 100) : 0;
  const inStock = p.stock > 0;

  return (
    <div className="group flex flex-col overflow-hidden rounded-card border border-stone-200 bg-white transition-all duration-200 hover:border-stone-300 hover:shadow-lift">
      {/* Ảnh sản phẩm */}
      <div className="relative aspect-square cursor-pointer overflow-hidden bg-white p-3">
        <div
          onClick={() => onView(p)}
          className="flex h-full w-full items-center justify-center transition-transform duration-300 group-hover:scale-[1.03]"
        >
          <Art src={p.imageUrl} type={p.art} alt={p.name} />
        </div>

        {discountPercent > 0 && (
          <span className="absolute left-2 top-2 rounded bg-price px-1.5 py-0.5 text-[11px] font-semibold leading-none text-white">
            -{discountPercent}%
          </span>
        )}

        <button
          onClick={(e) => {
            e.stopPropagation();
            toggleWishlist(p);
          }}
          className={`absolute right-2 top-2 z-10 flex h-7 w-7 items-center justify-center rounded-full transition-colors ${
            isFavorite
              ? "text-rose-600"
              : "text-stone-400 hover:text-rose-600"
          }`}
          title={isFavorite ? "Bỏ thích sản phẩm" : "Lưu vào sản phẩm yêu thích"}
          aria-label={isFavorite ? "Bỏ thích sản phẩm" : "Lưu vào sản phẩm yêu thích"}
        >
          <Heart className={`h-4 w-4 ${isFavorite ? "fill-rose-500 text-rose-500" : ""}`} strokeWidth={1.75} />
        </button>

        <div className="absolute inset-x-2 bottom-2 z-10 flex translate-y-1 items-center justify-center gap-1.5 opacity-0 transition-all duration-200 group-hover:translate-y-0 group-hover:opacity-100">
          {onQuickView && (
            <button
              onClick={(e) => {
                e.stopPropagation();
                onQuickView(p);
              }}
              className="flex h-7 items-center gap-1 rounded-md border border-stone-200 bg-white/95 px-2 text-[11px] font-medium text-stone-700 hover:border-stone-300 hover:text-brand"
              title="Xem nhanh thông số"
            >
              <Eye className="h-3.5 w-3.5" />
              <span>Xem nhanh</span>
            </button>
          )}
          <button
            onClick={(e) => {
              e.stopPropagation();
              toggle(p);
            }}
            className={`flex h-7 items-center gap-1 rounded-md border px-2 text-[11px] font-medium transition-colors ${
              isCompared
                ? "border-brand bg-brand text-white"
                : "border-stone-200 bg-white/95 text-stone-700 hover:border-stone-300 hover:text-brand"
            }`}
            title={isCompared ? "Đã có trong so sánh" : "Thêm vào so sánh"}
          >
            <Scale className="h-3.5 w-3.5" />
            <span>{isCompared ? "Đã thêm" : "So sánh"}</span>
          </button>
        </div>
      </div>

      {/* Thông tin */}
      <div className="flex flex-1 flex-col p-3">
        <div className="flex items-center justify-between text-[11px]">
          <span className="font-medium uppercase tracking-wide text-stone-400">{p.brand}</span>
          <span className={inStock ? "text-emerald-700" : "text-stone-400"}>
            {inStock ? "Còn hàng" : "Hết hàng"}
          </span>
        </div>

        <button
          onClick={() => onView(p)}
          className="mt-1.5 line-clamp-2 min-h-[38px] text-left text-[13px] font-medium leading-snug text-stone-800 transition-colors hover:text-brand"
          title={p.name}
        >
          {p.name}
        </button>

        <div className="mt-2 flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
          <span className="text-[15px] font-semibold text-price">{formatVnd(p.price)}</span>
          {p.old > p.price && (
            <span className="text-xs text-stone-400 line-through">{formatVnd(p.old)}</span>
          )}
        </div>

        <div className="mt-2 flex items-center justify-between text-[11px] text-stone-500">
          <div className="flex items-center gap-1">
            <Stars value={p.rate} size={11} />
            <span className="font-medium text-stone-700">{p.rate}</span>
            <span className="text-stone-400">({p.reviews})</span>
          </div>
          <span>Đã bán {p.sold}</span>
        </div>

        <button
          className="mt-3 flex h-9 w-full items-center justify-center gap-1.5 rounded-md bg-brand text-[13px] font-medium text-white transition-colors hover:bg-brand-dark disabled:cursor-not-allowed disabled:bg-stone-200 disabled:text-stone-500"
          onClick={() => onAdd(p)}
          disabled={!inStock}
        >
          <ShoppingCart className="h-4 w-4 shrink-0" strokeWidth={1.75} />
          <span>{inStock ? "Thêm vào giỏ" : "Tạm hết hàng"}</span>
        </button>
      </div>
    </div>
  );
}
