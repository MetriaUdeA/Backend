package com.udea.metria.seguimiento;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/seguimiento")
public class SeguimientoController {
	private final ProveedorPosicion proveedor;
	private final ServicioSeguimiento seguimiento;

	public SeguimientoController(ProveedorPosicion proveedor, ServicioSeguimiento seguimiento) {
		this.proveedor = proveedor;
		this.seguimiento = seguimiento;
	}

	@GetMapping("/vehiculos")
	public ResponseEntity<ProveedorPosicion.Instantanea> obtenerVehiculos() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(proveedor.obtenerVehiculos());
	}

	@PostMapping("/viajes")
	public ResponseEntity<?> iniciar(@RequestBody ServicioSeguimiento.Solicitud solicitud) {
		try {
			return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
					.body(seguimiento.iniciar(solicitud));
		} catch (IllegalArgumentException e) {
			return ResponseEntity.status(HttpStatus.CONFLICT).cacheControl(CacheControl.noStore()).build();
		}
	}

	@GetMapping("/viajes/{id}")
	public ResponseEntity<?> consultar(@PathVariable String id) {
		try {
			return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(seguimiento.consultar(id));
		} catch (java.util.NoSuchElementException e) {
			return ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build();
		}
	}

	@PostMapping("/viajes/{id}/confirmar")
	public ResponseEntity<?> confirmar(@PathVariable String id) {
		try {
			return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(seguimiento.confirmar(id));
		} catch (java.util.NoSuchElementException e) {
			return ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build();
		} catch (IllegalStateException e) {
			return ResponseEntity.status(HttpStatus.CONFLICT).cacheControl(CacheControl.noStore()).build();
		}
	}

	@DeleteMapping("/viajes/{id}")
	public ResponseEntity<?> finalizar(@PathVariable String id) {
		try {
			seguimiento.finalizar(id);
			return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
		} catch (java.util.NoSuchElementException e) {
			return ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build();
		}
	}
}
