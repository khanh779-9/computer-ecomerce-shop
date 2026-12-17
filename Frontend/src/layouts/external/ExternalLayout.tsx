import { useState } from "react";
import { Outlet, Link, useLocation } from "react-router-dom";
import { useCart } from "../../stores/cartStore";
import { useToast } from "../../stores/toastStore";
import { useCompare } from "../../stores/compareStore";
import { formatVnd, cartSubtotal } from "../../lib/cart";
import { CATS } from "../../data/products";
import { SmartSearch } from "../../components/search/SmartSearch";
import { MiniCartDrawer } from "../../components/cart/MiniCartDrawer";
import { OrderLookupModal } from "../../components/order/OrderLookupModal";
import { FloatingActions } from "../../components/common/FloatingActions";
import { CompareFloatingBar } from "../../components/compare/CompareFloatingBar";
import { NotificationDropdown } from "../../components/header/NotificationDropdown";
import { AccountMenu } from "../../components/header/AccountMenu";
import { AuthModal } from "../../components/header/AuthModal";
import { AiConsultantWidget } from "../../components/ai/AiConsultantWidget";
import {
  ShoppingCart,
  ShieldCheck,
  Truck,
  RotateCcw,
  CreditCard,
  Send,
  Cpu,
  Monitor,
  Scale,
  PhoneCall,
  MapPin,
  Mail,
  ChevronRight,
  Wrench,
} from "lucide-react";

const LAYOUT_CONTAINER = "mx-auto w-full max-w-[1280px] px-3 sm:px-5 lg:px-6";

export function ExternalLayout() {
  const { items, openDrawer } = useCart();
  const { count: compareCount } = useCompare();
  const toast = useToast();
  const location = useLocation();
  const [lookupOpen, setLookupOpen] = useState(false);
  const [newsletterEmail, setNewsletterEmail] = useState("");

  const totalCartCount = items.reduce((s, i) => s + i.qty, 0);
  const cartTotalAmount = cartSubtotal(items);

  const handleSubscribeNewsletter = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newsletterEmail || !newsletterEmail.includes("@")) {
      toast.error("Vui lòng nhập địa chỉ email hợp lệ.");
      return;
    }
    toast.success(
      "Đăng ký nhận bản tin khuyến mãi thành công! Ưu đãi 5% đã được gửi vào email.",
    );
    setNewsletterEmail("");
  };

  const isActiveCat = (c: string) => {
    const params = new URLSearchParams(location.search);
    const cat = params.get("category");
    if (c === "Tất cả") return location.pathname === "/products" && !cat;
    return cat === c;
  };

  return (
    <div className="flex min-h-screen flex-col bg-canvas text-stone-800">
      {/* Thanh tiện ích */}
      <div className="hidden border-b border-stone-200 bg-white md:block">
        <div className={`${LAYOUT_CONTAINER} flex h-9 items-center justify-between text-xs text-stone-500`}>
          <span>Hệ thống bán lẻ máy tính, linh kiện và phụ kiện chính hãng</span>
          <div className="flex items-center gap-5">
            <button onClick={() => setLookupOpen(true)} className="hover:text-brand">
              Tra cứu đơn hàng
            </button>
            <Link to="/warranty" className="hover:text-brand">
              Tra cứu bảo hành
            </Link>
            <Link to="/build-pc" className="hover:text-brand">
              Xây cấu hình PC
            </Link>
            <Link to="/compare" className="flex items-center gap-1 hover:text-brand">
              <Scale className="h-3.5 w-3.5" />
              So sánh{compareCount > 0 ? ` (${compareCount})` : ""}
            </Link>
          </div>
        </div>
      </div>

      {/* Header chính */}
      <header className="sticky top-0 z-30 border-b border-stone-200 bg-white">
        <div className={`${LAYOUT_CONTAINER} flex items-center gap-3 py-3 sm:gap-5`}>
          <Link to="/" className="flex shrink-0 items-center gap-2.5">
            <span className="flex h-9 w-9 items-center justify-center rounded-md bg-brand text-white">
              <Monitor className="h-5 w-5" strokeWidth={2} />
            </span>
            <span className="leading-tight">
              <span className="block text-[17px] font-bold tracking-tight text-stone-900">
                TechZone
              </span>
              <span className="block text-[10px] font-medium uppercase tracking-[0.18em] text-stone-400">
                Computer
              </span>
            </span>
          </Link>

          <div className="min-w-0 flex-1">
            <SmartSearch />
          </div>

          <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">
            <a
              href="tel:19008888"
              className="mr-1 hidden items-center gap-2 xl:flex"
            >
              <PhoneCall className="h-4 w-4 text-brand" strokeWidth={1.75} />
              <span className="leading-tight">
                <span className="block text-[10px] text-stone-400">Hotline bán hàng</span>
                <span className="block text-[13px] font-semibold text-stone-900">1900 8888</span>
              </span>
            </a>

            <NotificationDropdown />

            <AccountMenu onOpenLookup={() => setLookupOpen(true)} />

            <button
              onClick={openDrawer}
              className={`flex h-9 items-center gap-2 rounded-md border px-2.5 transition-colors ${
                location.pathname === "/cart"
                  ? "border-brand bg-brand-soft text-brand"
                  : "border-stone-200 bg-white text-stone-700 hover:border-stone-300"
              }`}
              aria-label="Giỏ hàng"
              title="Giỏ hàng"
            >
              <span className="relative flex">
                <ShoppingCart className="h-[18px] w-[18px]" strokeWidth={1.75} />
                {totalCartCount > 0 && (
                  <span className="absolute -right-1.5 -top-1.5 flex h-4 min-w-[16px] items-center justify-center rounded-full bg-brand px-1 text-[10px] font-semibold leading-none text-white">
                    {totalCartCount}
                  </span>
                )}
              </span>
              <span className="hidden flex-col items-start leading-tight lg:flex">
                <span className="text-[10px] text-stone-400">Giỏ hàng</span>
                <span className="text-xs font-semibold text-stone-900">
                  {formatVnd(cartTotalAmount)}
                </span>
              </span>
            </button>
          </div>
        </div>

        {/* Thanh danh mục */}
        <nav className="border-t border-stone-100" aria-label="Danh mục chính">
          <div className={`${LAYOUT_CONTAINER} flex items-center gap-1 overflow-x-auto py-1.5 no-scrollbar`}>
            <Link
              to="/products"
              className={`flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1.5 text-[13px] font-medium transition-colors ${
                location.pathname === "/products" && !new URLSearchParams(location.search).get("category")
                  ? "text-brand"
                  : "text-stone-700 hover:text-brand"
              }`}
            >
              Tất cả sản phẩm
            </Link>
            {CATS.filter((c) => c !== "Tất cả").map((c) => (
              <Link
                key={c}
                to={`/products?category=${encodeURIComponent(c)}`}
                className={`shrink-0 rounded-md px-2.5 py-1.5 text-[13px] font-medium transition-colors ${
                  isActiveCat(c) ? "text-brand" : "text-stone-700 hover:text-brand"
                }`}
              >
                {c}
              </Link>
            ))}
            <span className="mx-1 hidden h-4 w-px shrink-0 bg-stone-200 sm:block" />
            <Link
              to="/build-pc"
              className={`hidden shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1.5 text-[13px] font-medium transition-colors sm:flex ${
                location.pathname === "/build-pc" ? "text-brand" : "text-stone-700 hover:text-brand"
              }`}
            >
              <Wrench className="h-3.5 w-3.5" strokeWidth={1.75} />
              Xây cấu hình PC
            </Link>
            <Link
              to="/warranty"
              className={`hidden shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1.5 text-[13px] font-medium transition-colors sm:flex ${
                location.pathname === "/warranty" ? "text-brand" : "text-stone-700 hover:text-brand"
              }`}
            >
              <ShieldCheck className="h-3.5 w-3.5" strokeWidth={1.75} />
              Bảo hành
            </Link>
          </div>
        </nav>
      </header>

      {/* Nội dung */}
      <main className="w-full flex-1">
        <div className={`${LAYOUT_CONTAINER} py-4 sm:py-5`}>
          <Outlet />
        </div>
      </main>

      {/* Footer */}
      <footer className="mt-12 border-t border-stone-200 bg-white text-stone-600">
        <div className="border-b border-stone-100">
          <div className={`${LAYOUT_CONTAINER} grid grid-cols-2 gap-4 py-5 md:grid-cols-4`}>
            {[
              { icon: ShieldCheck, title: "Cam kết chính hãng", sub: "Linh kiện chính hãng, Full VAT" },
              { icon: Truck, title: "Giao hàng nhanh 2H", sub: "Freeship nội thành đơn từ 500K" },
              { icon: RotateCcw, title: "Đổi trả trong 30 ngày", sub: "Lỗi 1 đổi 1 tận nơi" },
              { icon: CreditCard, title: "Thanh toán linh hoạt", sub: "Chuyển khoản, thẻ ngân hàng, COD" },
            ].map(({ icon: Icon, title, sub }) => (
              <div key={title} className="flex items-start gap-2.5">
                <Icon className="mt-0.5 h-[18px] w-[18px] shrink-0 text-brand" strokeWidth={1.75} />
                <div>
                  <p className="text-[13px] font-medium text-stone-900">{title}</p>
                  <p className="mt-0.5 text-[11px] text-stone-500">{sub}</p>
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="py-9">
          <div className={`${LAYOUT_CONTAINER} grid grid-cols-1 gap-8 md:grid-cols-2 lg:grid-cols-5`}>
            <div className="space-y-3 lg:col-span-2">
              <div className="flex items-center gap-2">
                <span className="flex h-7 w-7 items-center justify-center rounded-md bg-brand text-white">
                  <Monitor className="h-4 w-4" strokeWidth={2} />
                </span>
                <span className="text-sm font-semibold text-stone-900">TechZone Computer</span>
              </div>
              <p className="max-w-sm text-xs leading-relaxed text-stone-500">
                Hệ thống bán lẻ laptop, PC Gaming, linh kiện phần cứng và thiết bị
                công nghệ chính hãng tại Việt Nam.
              </p>
              <div className="space-y-1.5 pt-1 text-xs text-stone-600">
                <p className="flex items-start gap-2">
                  <MapPin className="mt-0.5 h-3.5 w-3.5 shrink-0 text-stone-400" strokeWidth={1.75} />
                  <span><span className="font-medium text-stone-800">Showroom 1:</span> 123 Đường 3/2, Phường 11, Quận 10, TP.HCM</span>
                </p>
                <p className="flex items-start gap-2">
                  <MapPin className="mt-0.5 h-3.5 w-3.5 shrink-0 text-stone-400" strokeWidth={1.75} />
                  <span><span className="font-medium text-stone-800">Showroom 2:</span> 456 Thái Hà, Đống Đa, Hà Nội</span>
                </p>
                <p className="flex items-start gap-2">
                  <PhoneCall className="mt-0.5 h-3.5 w-3.5 shrink-0 text-stone-400" strokeWidth={1.75} />
                  <span><span className="font-medium text-stone-800">Hotline:</span> 1900 8888 (8:00 - 21:30)</span>
                </p>
                <p className="flex items-start gap-2">
                  <Mail className="mt-0.5 h-3.5 w-3.5 shrink-0 text-stone-400" strokeWidth={1.75} />
                  <span><span className="font-medium text-stone-800">Email:</span> support@techzone.vn</span>
                </p>
              </div>
            </div>

            <div className="space-y-3 text-xs">
              <h3 className="text-[13px] font-semibold text-stone-900">Hỗ trợ khách hàng</h3>
              <ul className="space-y-2 text-stone-500">
                <li>
                  <Link to="/warranty" className="flex items-center gap-1.5 text-stone-700 hover:text-brand">
                    <span>Tra cứu bảo hành &amp; RMA</span>
                    <span className="rounded bg-brand-soft px-1.5 py-0.5 text-[10px] font-medium text-brand">Mới</span>
                  </Link>
                </li>
                <li><Link to="/support/order-lookup" className="hover:text-brand">Tra cứu trạng thái đơn hàng</Link></li>
                <li><Link to="/support/shopping-guide" className="hover:text-brand">Hướng dẫn mua hàng online</Link></li>
                <li><Link to="/support/warranty-policy" className="hover:text-brand">Chính sách bảo hành &amp; đổi trả</Link></li>
                <li><Link to="/support/payment-guide" className="hover:text-brand">Hướng dẫn thanh toán</Link></li>
                <li><Link to="/support/shipping-policy" className="hover:text-brand">Chính sách vận chuyển</Link></li>
              </ul>
            </div>

            <div className="space-y-3 text-xs">
              <h3 className="text-[13px] font-semibold text-stone-900">Thanh toán &amp; vận chuyển</h3>
              <p className="text-[11px] text-stone-500">Phương thức thanh toán</p>
              <div className="flex flex-wrap gap-1.5">
                {["VNPay", "ATM Nội địa", "VNPAY-QR", "Visa", "Mastercard", "COD"].map((pay) => (
                  <span key={pay} className="rounded border border-stone-200 bg-stone-50 px-2 py-1 text-[11px] text-stone-600">
                    {pay}
                  </span>
                ))}
              </div>
              <p className="pt-1 text-[11px] text-stone-500">Đối tác vận chuyển</p>
              <div className="flex flex-wrap gap-1.5">
                {["GHTK", "Viettel Post", "AhaMove", "GHN"].map((ship) => (
                  <span key={ship} className="rounded border border-stone-200 bg-stone-50 px-2 py-1 text-[11px] text-stone-600">
                    {ship}
                  </span>
                ))}
              </div>
            </div>

            <div className="space-y-3 text-xs">
              <h3 className="text-[13px] font-semibold text-stone-900">Nhận ưu đãi qua email</h3>
              <p className="text-[11px] leading-relaxed text-stone-500">
                Đăng ký nhận mã giảm giá 5% cho đơn đầu tiên và thông báo khuyến mãi sớm nhất.
              </p>
              <form onSubmit={handleSubscribeNewsletter} className="space-y-2">
                <input
                  type="email"
                  value={newsletterEmail}
                  onChange={(e) => setNewsletterEmail(e.target.value)}
                  placeholder="Email của bạn"
                  className="h-9 w-full rounded-md border border-stone-300 px-3 text-xs focus:border-brand focus:outline-none"
                />
                <button
                  type="submit"
                  className="flex h-9 w-full items-center justify-center gap-1.5 rounded-md bg-brand text-xs font-medium text-white transition-colors hover:bg-brand-dark"
                >
                  <Send className="h-3.5 w-3.5" strokeWidth={1.75} />
                  <span>Đăng ký nhận tin</span>
                </button>
              </form>
            </div>
          </div>
        </div>

        <div className="border-t border-stone-200 bg-stone-50/60 py-4 text-xs text-stone-500">
          <div className={`${LAYOUT_CONTAINER} flex flex-col items-center justify-between gap-2 sm:flex-row`}>
            <span>© 2026 <strong className="font-medium text-stone-700">TechZone Computer</strong>. All rights reserved.</span>
            <span>Giấy phép ĐKKD số 0312345678 do Sở KH&amp;ĐT TP.HCM cấp</span>
          </div>
        </div>
      </footer>

      <MiniCartDrawer />
      <OrderLookupModal isOpen={lookupOpen} onClose={() => setLookupOpen(false)} />
      <AuthModal />
      <FloatingActions />
      <AiConsultantWidget />
      <CompareFloatingBar />
    </div>
  );
}
