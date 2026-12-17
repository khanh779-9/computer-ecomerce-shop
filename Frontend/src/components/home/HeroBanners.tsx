import { useNavigate } from "react-router-dom";
import { Art } from "../product/Art";
import {
  ChevronRight,
  Laptop,
  Cpu,
  Monitor,
  Keyboard,
  Mouse,
  HardDrive,
  Headphones,
  ShieldCheck,
  Truck,
  RotateCcw,
  Headset,
  ArrowRight,
  Wrench,
} from "lucide-react";

const CATEGORIES = [
  { name: "Laptop & MacBook", cat: "Laptop", icon: Laptop },
  { name: "PC Gaming & Đồ họa", cat: "PC Gaming", icon: Cpu },
  { name: "Linh kiện PC", cat: "Linh kiện PC", icon: HardDrive },
  { name: "Màn hình máy tính", cat: "Màn hình", icon: Monitor },
  { name: "Bàn phím cơ", cat: "Bàn phím", icon: Keyboard },
  { name: "Chuột gaming & văn phòng", cat: "Chuột", icon: Mouse },
  { name: "Tai nghe & Loa", cat: "Tai nghe & Loa", icon: Headphones },
];

const COMMITMENTS = [
  { icon: ShieldCheck, title: "Chính hãng 100%", sub: "Bảo hành 12 - 36 tháng, có VAT" },
  { icon: Truck, title: "Giao nhanh 2 giờ", sub: "Freeship nội thành đơn từ 500.000đ" },
  { icon: RotateCcw, title: "Đổi trả 30 ngày", sub: "Lỗi 1 đổi 1, làm việc tại nhà" },
  { icon: Headset, title: "Hỗ trợ kỹ thuật 24/7", sub: "Lắp ráp và cài đặt phần mềm miễn phí" },
];

export function HeroBanners() {
  const nav = useNavigate();

  return (
    <section className="w-full">
      <div className="grid grid-cols-1 gap-3 lg:grid-cols-12">
        {/* Danh mục sản phẩm */}
        <aside className="hidden rounded-card border border-stone-200 bg-white lg:flex lg:col-span-3 lg:flex-col">
          <div className="flex items-center gap-2 border-b border-stone-100 px-4 py-3">
            <span className="text-[13px] font-semibold uppercase tracking-wide text-stone-900">
              Danh mục sản phẩm
            </span>
          </div>
          <nav className="flex-1 p-2" aria-label="Danh mục sản phẩm">
            {CATEGORIES.map((item) => {
              const Icon = item.icon;
              return (
                <button
                  key={item.name}
                  onClick={() => nav(`/products?category=${encodeURIComponent(item.cat)}`)}
                  className="group flex w-full items-center justify-between rounded-md px-2.5 py-2 text-left text-[13px] text-stone-700 transition-colors hover:bg-stone-50 hover:text-brand"
                >
                  <span className="flex min-w-0 items-center gap-2.5">
                    <Icon className="h-4 w-4 shrink-0 text-stone-400 group-hover:text-brand" strokeWidth={1.75} />
                    <span className="truncate font-medium">{item.name}</span>
                  </span>
                  <ChevronRight className="h-3.5 w-3.5 shrink-0 text-stone-300 group-hover:text-brand" />
                </button>
              );
            })}
          </nav>
          <div className="border-t border-stone-100 p-3">
            <button
              onClick={() => nav("/build-pc")}
              className="flex w-full items-center justify-between rounded-md bg-stone-50 px-3 py-2.5 text-left hover:bg-stone-100"
            >
              <span className="flex items-center gap-2 text-[13px] font-medium text-stone-800">
                <Wrench className="h-4 w-4 text-brand" strokeWidth={1.75} />
                Xây cấu hình PC
              </span>
              <ArrowRight className="h-3.5 w-3.5 text-stone-400" />
            </button>
          </div>
        </aside>

        {/* Banner chính */}
        <div className="lg:col-span-6">
          <div className="grid h-full min-h-[320px] grid-cols-1 overflow-hidden rounded-card bg-[#1c1917] text-white sm:grid-cols-12">
            <div className="flex flex-col justify-center gap-3 p-5 sm:col-span-7 sm:p-7">
              <span className="text-[11px] font-medium uppercase tracking-[0.14em] text-orange-300">
                Laptop gaming &amp; đồ họa
              </span>
              <h1 className="text-xl font-semibold leading-snug tracking-tight sm:text-2xl md:text-[28px]">
                Máy tính, linh kiện và phụ kiện chính hãng
              </h1>
              <p className="max-w-md text-[13px] leading-relaxed text-stone-300">
                Laptop RTX 40 series, PC build theo ngân sách, màn hình 165Hz và
                phụ kiện gaming có sẵn tại TechZone.
              </p>
              <div className="flex flex-wrap items-center gap-3 pt-1">
                <button
                  onClick={() => nav("/products?category=Laptop")}
                  className="tz-btn bg-brand text-white hover:bg-brand-dark"
                >
                  Xem laptop gaming
                  <ArrowRight className="h-4 w-4" />
                </button>
                <span className="text-xs text-stone-400">
                  Ưu đãi đến 30% trong tháng
                </span>
              </div>
            </div>
            <div className="hidden items-center justify-center p-6 sm:col-span-5 sm:flex">
              <div className="flex aspect-square w-full max-w-[220px] items-center justify-center rounded-card bg-white/95 p-4">
                <Art type="laptop" tint="#fbbf24" alt="Laptop gaming" />
              </div>
            </div>
          </div>
        </div>

        {/* Ưu đãi phụ */}
        <div className="grid gap-3 sm:grid-cols-2 lg:col-span-3 lg:grid-cols-1">
          <button
            onClick={() => nav("/products?category=Laptop")}
            className="group flex items-center justify-between gap-3 rounded-card border border-stone-200 bg-white p-4 text-left transition-colors hover:border-stone-300"
          >
            <div>
              <p className="text-[11px] font-medium uppercase tracking-wide text-brand">
                Học tập &amp; văn phòng
              </p>
              <p className="mt-1 text-sm font-semibold text-stone-900">
                Laptop mỏng nhẹ, pin lâu
              </p>
              <p className="mt-0.5 text-xs text-stone-500">Từ 11.490.000đ</p>
            </div>
            <div className="h-16 w-16 shrink-0 rounded-md bg-stone-50 p-2">
              <Art type="laptop" tint="#38bdf8" alt="Laptop văn phòng" />
            </div>
          </button>

          <button
            onClick={() => nav("/build-pc")}
            className="group flex items-center justify-between gap-3 rounded-card border border-stone-200 bg-white p-4 text-left transition-colors hover:border-stone-300"
          >
            <div>
              <p className="text-[11px] font-medium uppercase tracking-wide text-brand">
                Build PC theo yêu cầu
              </p>
              <p className="mt-1 text-sm font-semibold text-stone-900">
                Chọn linh kiện, nhận cấu hình
              </p>
              <p className="mt-0.5 text-xs text-stone-500">Cấu hình từ 9.990.000đ</p>
            </div>
            <div className="h-16 w-16 shrink-0 rounded-md bg-stone-50 p-2">
              <Art type="pc" tint="#f97316" alt="PC Gaming" />
            </div>
          </button>
        </div>
      </div>

      {/* Cam kết */}
      <div className="mt-3 grid grid-cols-2 overflow-hidden rounded-card border border-stone-200 bg-white md:grid-cols-4">
        {COMMITMENTS.map(({ icon: Icon, title, sub }, idx) => (
          <div
            key={title}
            className={`flex items-start gap-2.5 p-3.5 ${idx > 0 ? "border-l border-stone-100" : ""} ${
              idx === 2 ? "max-md:border-l-0 max-md:border-t max-md:border-stone-100" : ""
            } ${idx === 3 ? "max-md:border-t max-md:border-stone-100" : ""}`}
          >
            <Icon className="mt-0.5 h-[18px] w-[18px] shrink-0 text-brand" strokeWidth={1.75} />
            <div>
              <p className="text-[13px] font-medium leading-tight text-stone-900">{title}</p>
              <p className="mt-0.5 text-[11px] leading-snug text-stone-500">{sub}</p>
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}
