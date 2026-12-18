'use client';

interface AadsBannerProps {
  unitId?: string;
  className?: string;
}

export default function AadsBanner({ unitId = '2466233', className = '' }: AadsBannerProps) {
  return (
    <div
      className={className}
      style={{ width: '100%', margin: 'auto', position: 'relative', zIndex: 10 }}
    >
      <iframe
        data-aa={unitId}
        src={`https://acceptable.a-ads.com/${unitId}/?size=Adaptive`}
        style={{
          border: 0,
          padding: 0,
          width: '70%',
          height: 'auto',
          overflow: 'hidden',
          display: 'block',
          margin: 'auto',
        }}
        title="Advertisement"
      />
    </div>
  );
}
