import { useEffect, useState } from "react";
import { ImagePlaceholderIcon } from "./Icons";

interface StickerThumbnailProps {
  src?: string | null;
  alt: string;
  size?: "sm" | "md" | "lg";
}

const SIZE_CLASSES: Record<NonNullable<StickerThumbnailProps["size"]>, string> = {
  sm: "h-[58px] w-[58px] rounded-[12px] p-1",
  md: "h-[67px] w-[67px] rounded-[14px] p-1",
  lg: "h-[77px] w-[77px] rounded-[16px] p-1.5",
};

export function StickerThumbnail({ src, alt, size = "md" }: StickerThumbnailProps) {
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    setFailed(false);
  }, [src]);

  return (
    <div
      className={`flex shrink-0 items-center justify-center overflow-hidden border border-line bg-nav ${SIZE_CLASSES[size]}`}
    >
      {src && !failed ? (
        <img
          src={src}
          alt={alt}
          className="h-full w-full object-contain"
          loading="lazy"
          onError={() => setFailed(true)}
        />
      ) : (
        <ImagePlaceholderIcon className="h-6 w-6 text-muted/70" />
      )}
    </div>
  );
}
