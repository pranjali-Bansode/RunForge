package com.runforge.backend.schedules;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {
 private final ScheduleService service;
 public ScheduleController(ScheduleService service){this.service=service;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public ScheduledTaskResponse create(@Valid @RequestBody ScheduleRequest request){return service.create(request);}
 @GetMapping public List<ScheduledTaskResponse> list(){return service.list();}
 @GetMapping("/{id}") public ScheduledTaskResponse get(@PathVariable UUID id){return service.get(id);}
 @PutMapping("/{id}") public ScheduledTaskResponse edit(@PathVariable UUID id,@Valid @RequestBody ScheduleRequest request){return service.edit(id,request);}
 @DeleteMapping("/{id}") public ScheduledTaskResponse delete(@PathVariable UUID id){return service.disable(id);}
 @PostMapping("/{id}/pause") public ScheduledTaskResponse pause(@PathVariable UUID id){return service.pause(id);}
 @PostMapping("/{id}/resume") public ScheduledTaskResponse resume(@PathVariable UUID id){return service.resume(id);}
 @GetMapping("/{id}/runs") public Page<ScheduledRunResponse> history(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){if(page<0||size<1||size>100)throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"page must be non-negative and size must be between 1 and 100.");return service.history(id,PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"scheduledOccurrence")));}
}
