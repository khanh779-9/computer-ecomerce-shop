import { ChevronRight } from 'lucide-react';
import { Link } from 'react-router-dom';

interface BrandShowcaseProps {
  onSelectBrand?: (brand: string) => void;
  selectedBrand?: string;
}

const BRANDS = [
  { name: 'ASUS', tag: 'Bo mạch & Laptop gaming' },
  { name: 'MSI', tag: 'VGA & Màn hình' },
  { name: 'Dell', tag: 'Laptop văn phòng & Màn hình' },
  { name: 'Apple', tag: 'MacBook & Phụ kiện' },
  { name: 'Gigabyte', tag: 'Mainboard & GPU AORUS' },
  { name: 'Corsair', tag: 'RAM, Nguồn & Case' },
  { name: 'Kingston', tag: 'SSD NVMe & RAM Fury' },
  { name: 'Logitech', tag: 'Chuột & Bàn phím cơ' },
  { name: 'Intel', tag: 'CPU Core i5, i7, i9' },
  { name: 'AMD', tag: 'CPU Ryzen & Card Radeon' },
];

export function BrandShowcase({ onSelectBrand, selectedBrand }: BrandShowcaseProps) {
  return (
    <section className="tz-section">
      <div className="flex items-center justify-between gap-3">
        <h2 className="tz-section-title">Thương hiệu chính hãng</h2>
        <Link to="/products" className="tz-more-link">
          <span>Tất cả sản phẩm</span>
          <ChevronRight className="h-3.5 w-3.5" />
        </Link>
      </div>

      <div className="mt-4 grid grid-cols-2 gap-2 sm:grid-cols-5 lg:grid-cols-10">
        {BRANDS.map((b) => {
          const isSelected = selectedBrand?.toLowerCase() === b.name.toLowerCase();
          return (
            <button
              key={b.name}
              title={b.tag}
              onClick={() => onSelectBrand && onSelectBrand(isSelected ? '' : b.name)}
              className={`flex h-12 items-center justify-center rounded-md border text-[13px] font-semibold transition-colors ${
                isSelected
                  ? 'border-brand bg-brand-soft text-brand'
                  : 'border-stone-200 bg-white text-stone-600 hover:border-stone-300 hover:text-brand'
              }`}
            >
              {b.name}
            </button>
          );
        })}
      </div>
    </section>
  );
}
