import type { Metadata, Viewport } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "سومر ميجر | Sumer Measure",
  description:
    "نظام المساحة والذرعة الهندسية بالواقع المعزز — مصمم لهاتف Samsung Galaxy S24 Ultra بالوضعين النهاري والليلي",
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  maximumScale: 1,
  viewportFit: "cover",
  themeColor: "#F7F9FC",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="ar" dir="rtl" data-theme="light">
      <body className="min-h-dvh antialiased selection:bg-amber-500/25">
        {children}
      </body>
    </html>
  );
}
