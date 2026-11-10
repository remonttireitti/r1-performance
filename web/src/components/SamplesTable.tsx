import { flagLabel, formatDateTime, formatNumber } from '../lib/format';
import type { Sample } from '../lib/api';

export function SamplesTable({
  samples,
  maxRows = 50,
}: {
  samples: Sample[];
  maxRows?: number;
}): JSX.Element {
  const rows = samples.slice(-maxRows).reverse();

  return (
    <div className="table-wrap">
      <table className="data-table">
        <thead>
          <tr>
            <th scope="col">Aika</th>
            <th scope="col" className="num">Imupaine</th>
            <th scope="col" className="num">Korkeapaine</th>
            <th scope="col" className="num">Imukaasu</th>
            <th scope="col" className="num">Tulistus</th>
            <th scope="col" className="num">Paineistuma</th>
            <th scope="col" className="num">Kylmäteho</th>
            <th scope="col" className="num">Sähköteho</th>
            <th scope="col" className="num">COP</th>
            <th scope="col">Varoitukset</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((sample) => (
            <tr key={String(sample.id)}>
              <td className="nowrap">{formatDateTime(sample.recordedAt)}</td>
              <td className="num">{formatNumber(sample.refrigerant.pLowBarG)}</td>
              <td className="num">{formatNumber(sample.refrigerant.pHighBarG)}</td>
              <td className="num">{formatNumber(sample.refrigerant.tSuctionC, 1)}</td>
              <td className="num">{formatNumber(sample.refrigerant.tLiquidC, 1)}</td>
              <td className="num">{formatNumber(sample.refrigerant.tDischargeC, 1)}</td>
              <td className="num">{formatNumber(sample.calculated.coolingCapacityKw)}</td>
              <td className="num">
                {formatNumber(sample.electrical.totalPowerKw ?? sample.electrical.powerKw)}
              </td>
              <td className="num strong">{formatNumber(sample.calculated.cop)}</td>
              <td>
                {sample.flags.length === 0 ? (
                  <span className="badge badge--ok">Ei varoituksia</span>
                ) : (
                  <span className="badge-group">
                    {sample.flags.map((flag) => (
                      <span className="badge badge--warn" key={flag}>
                        {flagLabel(flag)}
                      </span>
                    ))}
                  </span>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
