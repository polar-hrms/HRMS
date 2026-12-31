import { useQuery } from '@tanstack/react-query'
import { Combobox } from '../../components/ui/Combobox'
import {
  fetchCities,
  fetchCountries,
  fetchStates,
} from '../platform/api'

interface GeographyFieldsProps {
  values: Record<string, string>
  onChange: (name: string, value: string) => void
  disabled?: boolean
}

/**
 * Country -> State -> City selection backed by the platform reference lists.
 * The selected ids are submitted alongside the legacy text address fields.
 */
export function GeographyFields({ values, onChange, disabled = false }: GeographyFieldsProps) {
  const countriesQuery = useQuery({
    queryKey: ['reference-countries'],
    queryFn: fetchCountries,
    staleTime: 5 * 60_000,
  })

  const country = countriesQuery.data?.find((item) => item.countryId === values.countryId)
  const statesQuery = useQuery({
    queryKey: ['reference-states', country?.isoCode],
    queryFn: () => fetchStates(country?.isoCode ?? ''),
    enabled: Boolean(country?.isoCode),
    staleTime: 5 * 60_000,
  })

  const stateId = values.stateId
  const citiesQuery = useQuery({
    queryKey: ['reference-cities', stateId],
    queryFn: () => fetchCities(stateId ?? ''),
    enabled: Boolean(stateId),
    staleTime: 5 * 60_000,
  })

  return (
    <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
      <Combobox
        label="Country"
        name="geographyCountry"
        value={values.countryId ?? ''}
        placeholder="Select a country"
        disabled={disabled}
        loading={countriesQuery.isLoading}
        options={(countriesQuery.data ?? []).map((item) => ({
          value: item.countryId,
          label: item.name,
          hint: item.isoCode,
        }))}
        onChange={(value) => {
          onChange('countryId', value)
          onChange('stateId', '')
          onChange('cityId', '')
        }}
      />
      <Combobox
        label="State"
        name="geographyState"
        value={values.stateId ?? ''}
        placeholder="Select a state"
        disabled={disabled || !values.countryId}
        loading={statesQuery.isLoading}
        options={(statesQuery.data ?? []).map((item) => ({
          value: item.stateId,
          label: item.name,
          hint: item.code,
        }))}
        onChange={(value) => {
          onChange('stateId', value)
          onChange('cityId', '')
        }}
      />
      <Combobox
        label="City"
        name="geographyCity"
        value={values.cityId ?? ''}
        placeholder="Select a city"
        disabled={disabled || !values.stateId}
        loading={citiesQuery.isLoading}
        options={(citiesQuery.data ?? []).map((item) => ({
          value: item.cityId,
          label: item.name,
          hint: item.pinCode ?? undefined,
        }))}
        onChange={(value) => onChange('cityId', value)}
      />
    </div>
  )
}
