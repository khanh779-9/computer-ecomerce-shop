import { useEffect, useState } from "react";
import { useNavigate, Link } from "react-router-dom";
import { ProductCard } from "../../../components/product/ProductCard";
import { ProductCardSkeleton } from "../../../components/product/ProductCardSkeleton";
import { QuickViewModal } from "../../../components/product/QuickViewModal";
import { HeroBanners } from "../../../components/home/HeroBanners";
import { FlashSaleSection } from "../../../components/home/FlashSaleSection";
import { VoucherClaimSection } from "../../../components/home/VoucherClaimSection";
import { BrandShowcase } from "../../../components/home/BrandShowcase";
import { fetchProducts } from "../../../services/productService";
import { useCart } from "../../../stores/cartStore";
import { useToast } from "../../../stores/toastStore";
import type { Product } from "../../../types";
import { ChevronRight } from "lucide-react";

interface ShelfProps {
  title: string;
  subtitle: string;
  to: string;
  products: Product[];
  loading: boolean;
  onView: (p: Product) => void;
  onAdd: (p: Product) => void;
  onQuickView: (p: Product) => void;
}

function ProductShelf({
  title,
  subtitle,
  to,
  products,
  loading,
  onView,
  onAdd,
  onQuickView,
}: ShelfProps) {
  return (
    <section className="tz-section">
      <div className="flex flex-wrap items-end justify-between gap-2">
        <div>
          <h2 className="tz-section-title">{title}</h2>
          <p className="mt-0.5 text-xs text-stone-500">{subtitle}</p>
        </div>
        <Link to={to} className="tz-more-link shrink-0">
          <span>Xem tất cả</span>
          <ChevronRight className="h-3.5 w-3.5" />
        </Link>
      </div>

      <div className="mt-4 grid grid-cols-2 gap-3 md:grid-cols-3 lg:grid-cols-4">
        {loading
          ? Array.from({ length: 4 }).map((_, i) => <ProductCardSkeleton key={i} />)
          : products.map((p) => (
              <ProductCard
                key={p.id}
                p={p}
                onView={onView}
                onAdd={onAdd}
                onQuickView={onQuickView}
              />
            ))}
      </div>
    </section>
  );
}

export function HomePage() {
  const nav = useNavigate();
  const { add } = useCart();
  const toast = useToast();

  const [allProducts, setAllProducts] = useState<Product[]>([]);
  const [loading, setLoading] = useState(true);
  const [quickViewProduct, setQuickViewProduct] = useState<Product | null>(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    fetchProducts()
      .then((data) => {
        if (active) {
          setAllProducts(data);
          setLoading(false);
        }
      })
      .catch(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const handleAddToCart = (p: Product) => {
    add(p);
    toast.success(`Đã thêm "${p.name}" vào giỏ hàng!`);
  };

  const handleSelectBrand = (brand: string) => {
    if (brand) {
      nav(`/products?brand=${encodeURIComponent(brand)}`);
    } else {
      nav("/products");
    }
  };

  const laptops = allProducts.filter((p) => p.cat === "Laptop").slice(0, 4);
  const pcAndParts = allProducts
    .filter((p) => p.cat === "PC Gaming" || p.cat === "Linh kiện PC")
    .slice(0, 4);
  const monitorsAndPeripherals = allProducts
    .filter((p) => p.cat === "Màn hình" || p.cat === "Bàn phím" || p.cat === "Chuột")
    .slice(0, 4);

  return (
    <div className="w-full space-y-4 pb-12">
      <HeroBanners />

      <FlashSaleSection products={allProducts} />

      <VoucherClaimSection />

      <ProductShelf
        title="Laptop mới về"
        subtitle="Laptop gaming RTX 40 series, MacBook và ultrabook mỏng nhẹ"
        to="/products?category=Laptop"
        products={laptops}
        loading={loading}
        onView={(x) => nav(`/products/${x.id}`)}
        onAdd={handleAddToCart}
        onQuickView={setQuickViewProduct}
      />

      <ProductShelf
        title="PC Gaming & linh kiện"
        subtitle="Card đồ họa, CPU Intel & AMD, RAM, nguồn và vỏ case"
        to="/products?category=Linh%20ki%E1%BB%87n%20PC"
        products={pcAndParts}
        loading={loading}
        onView={(x) => nav(`/products/${x.id}`)}
        onAdd={handleAddToCart}
        onQuickView={setQuickViewProduct}
      />

      <ProductShelf
        title="Màn hình & thiết bị ngoại vi"
        subtitle="Màn hình tần số quét cao, bàn phím cơ và chuột gaming"
        to="/products?category=M%C3%A0n%20h%C3%ACnh"
        products={monitorsAndPeripherals}
        loading={loading}
        onView={(x) => nav(`/products/${x.id}`)}
        onAdd={handleAddToCart}
        onQuickView={setQuickViewProduct}
      />

      <BrandShowcase onSelectBrand={handleSelectBrand} />

      <QuickViewModal
        product={quickViewProduct}
        onClose={() => setQuickViewProduct(null)}
      />
    </div>
  );
}
export default HomePage;
